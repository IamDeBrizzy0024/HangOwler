package com.hangowler.nativebeta

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.net.Uri
import android.os.Build
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.Constraints
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkInfo
import androidx.work.BackoffPolicy
import androidx.lifecycle.Observer
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.TimeUnit
import java.security.MessageDigest
import kotlin.coroutines.resume
import org.json.JSONObject

/**
 * Durable, OS-scheduled cloud attachment upload. The source URI must have a persisted
 * read grant (the document picker requests one before enqueueing this work).
 */
class CloudAttachmentUploadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val conversationId = inputData.getString(KEY_CONVERSATION).orEmpty()
        val uriText = inputData.getString(KEY_URI).orEmpty()
        val messageRef = inputData.getString(KEY_MESSAGE_REF).orEmpty()
        if (conversationId.isBlank() || uriText.isBlank() || messageRef.isBlank()) {
            return Result.failure(output("Invalid background upload request.", 400))
        }
        val preferences = applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        // WorkManager Data is limited to 10 KiB. Keep potentially long chat text in
        // app-private preferences and pass only a short reference through WorkManager.
        val messageText = preferences.getString(messageRef, null)
            ?: run {
                preferences.edit().remove(messageRef).apply()
                return Result.failure(output("The pending attachment message could not be restored.", 400))
            }

        val notificationManager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notificationId = NOTIFICATION_ID + (id.hashCode() and 0x0FFFFFFF)
        val channelId = "hangowler_attachment_uploads"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            notificationManager.createNotificationChannel(
                NotificationChannel(channelId, "File uploads", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val notification: Notification = NotificationCompat.Builder(applicationContext, channelId)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle("Uploading file to HangOwler")
            .setContentText("Preparing secure cloud transfer")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
        val foreground = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else ForegroundInfo(notificationId, notification)
        setForeground(foreground)

        val uri = runCatching { Uri.parse(uriText) }.getOrNull()
            ?: run {
                preferences.edit().remove(messageRef).apply()
                return Result.failure(output("The selected file reference is invalid.", 400))
            }
        // Stable across WorkManager retries and a fresh enqueue after the app is reopened.
        // Do not key server resumability to WorkRequest UUID: every new request gets a new UUID.
        val stableKey = MessageDigest.getInstance("SHA-256")
            .digest((conversationId + "\n" + uriText).toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        val uploadIdKey = "upload_id_$stableKey"
        val resumeId = preferences.getString(uploadIdKey, null)
        val api = HangOwlerApi(applicationContext)
        val uploaded = api.uploadCloudAttachment(
            conversationId = conversationId,
            uri = uri,
            messageText = messageText,
            resumeUploadId = resumeId,
            onSession = { uploadId -> preferences.edit().putString(uploadIdKey, uploadId).apply() },
            onProgress = { bytes, total ->
                setProgressAsync(Data.Builder().putLong("uploaded", bytes).putLong("total", total).build())
                val percent = if (total > 0) (bytes * 100L / total).toInt() else 0
                val updated = NotificationCompat.Builder(applicationContext, channelId)
                    .setSmallIcon(android.R.drawable.stat_sys_upload)
                    .setContentTitle("Uploading file to HangOwler")
                    .setContentText("$percent% uploaded")
                    .setProgress(100, percent, false)
                    .setOngoing(true)
                    .setOnlyAlertOnce(true)
                    .build()
                notificationManager.notify(notificationId, updated)
            }
        )
        if (uploaded.isSuccess) {
            preferences.edit().remove(uploadIdKey).remove(messageRef).apply()
            notificationManager.cancel(notificationId)
            return Result.success(output(uploaded.raw, uploaded.status, uploaded.json?.toString()))
        }
        val retryable = uploaded.status == 0 || uploaded.status == 408 ||
            uploaded.status == 429 || uploaded.status >= 500
        if (retryable && runAttemptCount < 8) return Result.retry()
        // A missing/mismatched server session must not poison every later user retry.
        if (uploaded.status == 404 || uploaded.status == 409) {
            preferences.edit().remove(uploadIdKey).apply()
        }
        preferences.edit().remove(messageRef).apply()
        notificationManager.cancel(notificationId)
        return Result.failure(output(uploaded.raw.ifBlank { uploaded.errorMessage }, uploaded.status, uploaded.json?.toString()))
    }

    private fun output(raw: String, status: Int, json: String? = null): Data =
        Data.Builder().putString("raw", raw).putInt("status", status)
            .putString("json", json).build()

    companion object {
        const val KEY_CONVERSATION = "conversation_id"
        const val KEY_URI = "content_uri"
        const val KEY_MESSAGE_REF = "message_ref"
        private const val PREFS = "hangowler_attachment_work"
        private const val NOTIFICATION_ID = 7412
    }
}


/** Enqueues the upload independently of the chat screen and observes its durable WorkManager state. */
object CloudAttachmentUpload {
    suspend fun enqueueAndAwait(
        context: Context,
        conversationId: String,
        uri: Uri,
        messageText: String,
        onProgress: (Long, Long) -> Unit
    ): ApiResult = suspendCancellableCoroutine { continuation ->
        val requestId = java.util.UUID.randomUUID()
        val messageRef = "message_$requestId"
        val preferences = context.applicationContext.getSharedPreferences("hangowler_attachment_work", Context.MODE_PRIVATE)
        if (!preferences.edit().putString(messageRef, messageText).commit()) {
            continuation.resume(ApiResult(500, "Could not save the attachment message for background upload.", null))
            return@suspendCancellableCoroutine
        }
        val request = OneTimeWorkRequestBuilder<CloudAttachmentUploadWorker>()
            .setId(requestId)
            .setInputData(
                Data.Builder()
                    .putString(CloudAttachmentUploadWorker.KEY_CONVERSATION, conversationId)
                    .putString(CloudAttachmentUploadWorker.KEY_URI, uri.toString())
                    .putString(CloudAttachmentUploadWorker.KEY_MESSAGE_REF, messageRef)
                    .build()
            )
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        val workManager = WorkManager.getInstance(context.applicationContext)
        val workInfo = workManager.getWorkInfoByIdLiveData(request.id)
        lateinit var observer: Observer<WorkInfo?>
        observer = Observer { info ->
            if (!continuation.isActive || info == null) return@Observer
            val progress = info.progress
            onProgress(progress.getLong("uploaded", 0L), progress.getLong("total", 0L))
            when (info.state) {
                WorkInfo.State.SUCCEEDED, WorkInfo.State.FAILED, WorkInfo.State.CANCELLED -> {
                    val data = info.outputData
                    val status = data.getInt("status", if (info.state == WorkInfo.State.SUCCEEDED) 200 else 500)
                    val raw = data.getString("raw").orEmpty()
                    val jsonText = data.getString("json")
                    val parsed = runCatching { jsonText?.let { org.json.JSONObject(it) } }.getOrNull()
                    val result = ApiResult(status, raw, parsed)
                    if (continuation.isActive) continuation.resume(result)
                    workInfo.removeObserver(observer)
                }
                else -> Unit
            }
        }
        workInfo.observeForever(observer)
        continuation.invokeOnCancellation {
            workInfo.removeObserver(observer)
            // Deliberately do not cancel the WorkRequest: the transfer must survive leaving the chat.
        }
        workManager.enqueue(request)
    }
}
