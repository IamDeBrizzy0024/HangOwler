package com.hangowler.nativebeta

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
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
        val messageText = inputData.getString(KEY_MESSAGE).orEmpty()
        if (conversationId.isBlank() || uriText.isBlank()) {
            return Result.failure(output("Invalid background upload request.", 400))
        }

        val notificationManager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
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
        setForeground(ForegroundInfo(NOTIFICATION_ID, notification))

        val uri = runCatching { Uri.parse(uriText) }.getOrNull()
            ?: return Result.failure(output("The selected file reference is invalid.", 400))
        val preferences = applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val uploadIdKey = "upload_id_$id"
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
                notificationManager.notify(NOTIFICATION_ID, updated)
            }
        )
        if (uploaded.isSuccess) {
            preferences.edit().remove(uploadIdKey).apply()
            notificationManager.cancel(NOTIFICATION_ID)
            return Result.success(output(uploaded.raw, uploaded.status, uploaded.json?.toString()))
        }
        val retryable = uploaded.status == 0 || uploaded.status == 408 ||
            uploaded.status == 429 || uploaded.status >= 500
        if (retryable && runAttemptCount < 8) return Result.retry()
        notificationManager.cancel(NOTIFICATION_ID)
        return Result.failure(output(uploaded.raw.ifBlank { uploaded.errorMessage }, uploaded.status, uploaded.json?.toString()))
    }

    private fun output(raw: String, status: Int, json: String? = null): Data =
        Data.Builder().putString("raw", raw).putInt("status", status)
            .putString("json", json).build()

    companion object {
        const val KEY_CONVERSATION = "conversation_id"
        const val KEY_URI = "content_uri"
        const val KEY_MESSAGE = "message_text"
        private const val PREFS = "hangowler_attachment_work"
        private const val NOTIFICATION_ID = 7412
    }
}
