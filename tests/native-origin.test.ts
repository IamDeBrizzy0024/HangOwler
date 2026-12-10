import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";

const api = readFileSync(
  new URL("../native-android/app/src/main/java/com/hangowler/nativebeta/HangOwlerApi.kt", import.meta.url),
  "utf8",
);
const worker = readFileSync(new URL("../worker/index.ts", import.meta.url), "utf8");
const activity = readFileSync(
  new URL("../native-android/app/src/main/java/com/hangowler/nativebeta/MainActivity.kt", import.meta.url),
  "utf8",
);

const callEngine = readFileSync(
  new URL("../native-android/app/src/main/java/com/hangowler/nativebeta/NativeCallEngine.kt", import.meta.url),
  "utf8",
);
const messaging = readFileSync(
  new URL("../native-android/app/src/main/java/com/hangowler/nativebeta/HangOwlerMessagingService.kt", import.meta.url),
  "utf8",
);
const notifications = readFileSync(
  new URL("../native-android/app/src/main/java/com/hangowler/nativebeta/HangOwlerNotifications.kt", import.meta.url),
  "utf8",
);
const callInvitationsMigration = readFileSync(
  new URL("../migrations/0030_call_invitations.sql", import.meta.url),
  "utf8",
);

test("worker still rejects state-changing /api requests without its own Origin", () => {
  assert.match(worker, /origin !== url\.origin\) return error\("Cross-origin request blocked\.", 403\)/);
});

test("native client sends the worker's own Origin on every state-changing worker request", () => {
  assert.match(api, /private val workerOrigin: String/);
  // shared JSON helper (sign-in link, profile, messages...) and both OkHttp part uploads
  assert.equal((api.match(/setRequestProperty\("Origin", workerOrigin\)/g) ?? []).length, 1);
  assert.equal((api.match(/\.header\("Origin", workerOrigin\)/g) ?? []).length, 2);
});

test("native client never sends the worker Origin to Google's Identity Toolkit", () => {
  const start = api.indexOf("private suspend fun firebaseAuthRequest");
  const end = api.indexOf("suspend fun currentUser");
  assert.ok(start > 0 && end > start);
  assert.doesNotMatch(api.slice(start, end), /Origin/);
});

test("native API and Orion updater target the production Worker, not the isolated test Worker", () => {
  assert.doesNotMatch(api, /test-firebase-auth-verification-hangowler/);
  const updater = readFileSync(
    new URL("../native-android/app/src/main/java/com/hangowler/nativebeta/OrionUpdateEngine.kt", import.meta.url),
    "utf8",
  );
  assert.match(api, /https:\/\/hangowler\.iamdebrizzy\.workers\.dev/);
  assert.ok(updater.includes('private const val BASE_URL = "https://hangowler.iamdebrizzy.workers.dev"'));
  assert.ok(updater.includes('private const val UPDATE_FEED = "$BASE_URL/api/nativebeta/app-update"'));
  assert.ok(updater.includes('private const val APK_FEED = "$BASE_URL/api/nativebeta/app-update/apk"'));
  assert.doesNotMatch(updater, /test-firebase-auth-verification-hangowler/);
});

test("NativeBeta launcher uses the supplied owl artwork on adaptive and legacy Android launchers", () => {
  const asset = readFileSync(new URL("../native-android/app/src/main/res/drawable-nodpi/ic_launcher_art.webp", import.meta.url));
  assert.equal(asset.toString("ascii", 0, 4), "RIFF");
  assert.equal(asset.toString("ascii", 8, 12), "WEBP");
  for (const path of [
    "../native-android/app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml",
    "../native-android/app/src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml",
    "../native-android/app/src/main/res/mipmap-anydpi/ic_launcher.xml",
    "../native-android/app/src/main/res/mipmap-anydpi/ic_launcher_round.xml",
  ]) {
    const xml = readFileSync(new URL(path, import.meta.url), "utf8");
    assert.match(xml, /ic_launcher_art/);
  }
});

test("Firebase session restoration serializes rotating refresh-token recovery", () => {
  assert.ok(api.includes("private val sessionRestoreMutex = Mutex()"));
  assert.ok(api.includes("sessionRestoreMutex.withLock"));
  assert.ok(api.includes("if (!sessionCookie.isNullOrBlank()) return@withLock true"));
});
test("legacy Capacitor APK updater uses the production Worker, not the isolated test Worker", () => {
  const updater = readFileSync(new URL("../src/nativeApkUpdater.ts", import.meta.url), "utf8");
  assert.doesNotMatch(updater, /test-firebase-auth-verification-hangowler/);
});

test("NativeBeta preserves the original HangOwler install identity and exposes Google sign-in", () => {
  const gradle = readFileSync(new URL("../native-android/app/build.gradle.kts", import.meta.url), "utf8");
  const activity = readFileSync(new URL("../native-android/app/src/main/java/com/hangowler/nativebeta/MainActivity.kt", import.meta.url), "utf8");
  assert.match(gradle, /applicationId = "com\.hangowler\.beta"/);
  assert.match(activity, /Continue with Google/);
  assert.match(activity, /firebaseSignInWithGoogle/);
  assert.match(activity, /R\.drawable\.ic_launcher_art/);
  assert.doesNotMatch(activity, /R\.mipmap\.ic_launcher_foreground/);
  assert.match(api, /accounts:signInWithIdp/);
});
test("native conversations use the authenticated live room with polling fallback", () => {
  assert.match(api, /fun connectConversationLive\(/);
  assert.match(api, /\/api\/conversations\/\$conversationId\/live/);
  assert.match(api, /\.header\("Cookie", cookie\)/);
  assert.ok(worker.includes("const liveMatch = path.match("));
  assert.ok(worker.includes("/live$/i"));
  assert.match(activity, /DisposableEffect\(conversationId, api\)/);
  assert.match(activity, /delay\(15_000L\)/);
});

test("native contact discovery processes every consented address in bounded batches", () => {
  assert.match(activity, /emails\.chunked\(100\)/);
  assert.doesNotMatch(activity, /emails\.chunked\(100\)\.take\(/);
  assert.match(api, /suspend fun matchContacts\(emails: List<String>\)/);
});

test("NativeBeta preserves legacy pre-Firebase account login", () => {
  const activity = readFileSync(
    new URL("../native-android/app/src/main/java/com/hangowler/nativebeta/MainActivity.kt", import.meta.url),
    "utf8",
  );
  assert.match(api, /suspend fun legacySignIn\(identifier: String, password: String\)/);
  assert.match(api, /request\("\/api\/auth\/login", "POST"/);
  assert.match(activity, /api\.legacySignIn\(identifier, password\)/);
  assert.match(activity, /Email or username/);
});
test("NativeBeta Firebase Messaging config matches the preserved Android application ID", () => {
  const gradle = readFileSync(new URL("../native-android/app/build.gradle.kts", import.meta.url), "utf8");
  const rootGradle = readFileSync(new URL("../native-android/build.gradle.kts", import.meta.url), "utf8");
  const firebase = JSON.parse(readFileSync(new URL("../native-android/app/google-services.json", import.meta.url), "utf8"));
  const manifest = readFileSync(new URL("../native-android/app/src/main/AndroidManifest.xml", import.meta.url), "utf8");
  assert.ok(rootGradle.includes('id("com.google.gms.google-services")'));
  assert.ok(gradle.includes('id("com.google.gms.google-services")'));
  assert.ok(gradle.includes('implementation("com.google.firebase:firebase-messaging:'));
  assert.equal(firebase.project_info.project_id, "nightowler-15dd5");
  assert.ok(firebase.client.some((client: any) => client.client_info.android_client_info.package_name === "com.hangowler.beta"));
  assert.ok(manifest.includes(".HangOwlerMessagingService"));
});

test("Firebase email and Google sign-in persist refresh tokens for session recovery", () => {
  assert.ok(api.includes("fun rememberFirebaseRefreshToken(refreshToken: String)"));
  assert.ok(activity.includes("api.rememberFirebaseRefreshToken(firebaseRefreshToken)"));
  assert.ok(activity.includes('api.rememberFirebaseRefreshToken(signed.json?.optString("refreshToken").orEmpty())'));
});
test("call ringtone is independent and signed-out devices stop showing FCM alerts", () => {
  assert.ok(notifications.includes("fun callSoundMode(context: Context)"));
  assert.ok(notifications.includes('getString("call_sound_choice", null)'));
  assert.ok(notifications.includes('getString("sound_choice", SOUND_OWL)'));
  assert.ok(notifications.includes('p.edit().putString("call_sound_choice", selected).apply()'));
  assert.ok(notifications.includes("fun rememberFcmToken(context: Context, token: String)"));
  assert.ok(notifications.includes("fun savedFcmToken(context: Context): String?"));
  assert.ok(api.includes("HangOwlerNotifications.savedFcmToken(appContext)"));
  assert.ok(api.includes("unregisterFcmToken(fcmToken)"));
  assert.ok(api.includes("HangOwlerNotifications.clearFcmToken(appContext)"));
  assert.ok(activity.includes('notificationPrefs.getString("call_sound_choice"'));
  assert.ok(activity.includes("HangOwlerNotifications.rememberFcmToken(appContext, token)"));
  assert.ok(activity.includes('notificationPrefs.edit().putString("call_sound_choice", callSoundChoice).apply()'));
  assert.ok(activity.includes('NotificationToggle("Notification sound", "For message notifications only"'));
  assert.ok(activity.includes('Text(appText("Call ringtone", activeAppLanguage)'));
  assert.ok(callEngine.includes("HangOwlerNotifications.callSoundMode(app)"));
  assert.ok(messaging.includes("HangOwlerNotifications.callSoundMode(this)"));
  assert.ok(messaging.includes("HangOwlerNotifications.rememberFcmToken(applicationContext, token)"));
  assert.ok(messaging.includes("HangOwlerApi(applicationContext).sessionCookieHeader().isNullOrBlank()"));
});
test("incoming calls persist offline offers and wake Android through FCM", () => {
  assert.ok(callInvitationsMigration.includes("CREATE TABLE IF NOT EXISTS call_invitations"));
  assert.ok(worker.includes('path === "/api/calls/pending"'));
  assert.ok(worker.includes("INSERT OR IGNORE INTO call_invitations"));
  assert.ok(worker.includes("sendFcmIncomingCallPush"));
  assert.ok(worker.includes('kind: "call-incoming"'));
  assert.ok(api.includes('request("/api/calls/pending")'));
  assert.ok(callEngine.includes("loadPendingCallInvitations()"));
  assert.ok(callEngine.includes("api.pendingCallInvitations()"));
  assert.ok(callEngine.includes("NativeCallRuntime.activeCallId = callId"));
  assert.ok(messaging.includes('data["kind"] == "call-incoming"'));
  assert.ok(messaging.includes("NativeCallRuntime.shouldSuppressNotification(callId)"));
  assert.ok(messaging.includes("HangOwlerNotifications.callChannelId(this)"));
  assert.ok(notifications.includes("fun callChannelId(context: Context)"));
  assert.ok(activity.includes("HangOwlerMessagingService.EXTRA_CALL_ID"));
  assert.ok(activity.includes("selected = Destination.Calls"));
});
test("Orion updater and Worker agree on the chunked NativeBeta APK download route", () => {
  const updater = readFileSync(new URL("../native-android/app/src/main/java/com/hangowler/nativebeta/OrionUpdateEngine.kt", import.meta.url), "utf8");
  assert.ok(updater.includes("/api/nativebeta/app-update/apk"));
  assert.ok(worker.includes('path === "/api/nativebeta/app-update/apk"'));
  assert.ok(worker.includes("function nativeApkChunksStream"));
  assert.ok(worker.includes('metadata.apkStorage === "kv-chunks"'));
  assert.ok(worker.includes("NATIVE_APK_KV_MAX_CHUNKS"));
});
test("NativeBeta requests Android 13+ notification permission after sign-in", () => {
  const manifest = readFileSync(new URL("../native-android/app/src/main/AndroidManifest.xml", import.meta.url), "utf8");
  const activity = readFileSync(
    new URL("../native-android/app/src/main/java/com/hangowler/nativebeta/MainActivity.kt", import.meta.url),
    "utf8",
  );
  assert.match(manifest, /android\.permission\.POST_NOTIFICATIONS/);
  assert.match(activity, /RequestPermission\(\)/);
  assert.match(activity, /notificationPermissionLauncher\.launch\(Manifest\.permission\.POST_NOTIFICATIONS\)/);
});


test("notification taps update Compose navigation without recreating the WebRTC Activity", () => {
  assert.ok(activity.includes("private val notificationIntentState = mutableStateOf<Intent?>(null)"));
  assert.ok(activity.includes("HangOwlerNativeApp(notificationIntentState.value)"));
  assert.ok(activity.includes("notificationIntentState.value = intent"));
  assert.ok(activity.includes("LaunchedEffect(notificationIntent)"));
  assert.ok(!activity.includes("Finish the active call before opening another notification."));
  assert.ok(callEngine.includes("NativeCallRuntime.activeCallId = callId"));
  assert.ok(callEngine.includes("NativeCallRuntime.markFinished(it)"));
});

test("cloud attachment downloads verify the stored SHA-256 before publishing files", () => {
  const integrity = readFileSync(
    new URL("../native-android/app/src/main/java/com/hangowler/nativebeta/AttachmentIntegrity.kt", import.meta.url),
    "utf8",
  );
  assert.ok(worker.includes('"x-attachment-sha256":attachment.sha256'));
  assert.ok(worker.includes('"x-attachment-sha256": attachment.sha256'));
  assert.ok(api.includes('getHeaderField("x-attachment-sha256")'));
  assert.equal(api.split("sha256FileMatches(partial, expectedSha256)").length - 1, 2);
  assert.ok(integrity.includes("MessageDigest.isEqual"));
  assert.ok(integrity.includes("file.inputStream().buffered"));
});


test("native calls use microphone and camera foreground-service types", () => {
  const manifest = readFileSync(
    new URL("../native-android/app/src/main/AndroidManifest.xml", import.meta.url),
    "utf8",
  );
  const service = readFileSync(
    new URL("../native-android/app/src/main/java/com/hangowler/nativebeta/NativeCallForegroundService.kt", import.meta.url),
    "utf8",
  );
  assert.ok(manifest.includes("FOREGROUND_SERVICE_MICROPHONE"));
  assert.ok(manifest.includes("FOREGROUND_SERVICE_CAMERA"));
  assert.ok(manifest.includes('android:foregroundServiceType="microphone|camera"'));
  assert.ok(callEngine.includes("NativeCallForegroundService.start(app, callId.orEmpty(), name, video)"));
  assert.ok(callEngine.includes("NativeCallForegroundService.stop(app)"));
  assert.ok(service.includes("ServiceCompat.startForeground"));
  assert.ok(service.includes("FOREGROUND_SERVICE_TYPE_MICROPHONE"));
  assert.ok(service.includes("FOREGROUND_SERVICE_TYPE_CAMERA"));
});

test("NativeBeta Google Credential Manager uses the Web OAuth client from this exact Firebase project", () => {
  const firebase = JSON.parse(readFileSync(new URL("../native-android/app/google-services.json", import.meta.url), "utf8"));
  const client = firebase.client.find((entry: any) => entry.client_info.android_client_info.package_name === "com.hangowler.beta");
  const webClient = client?.oauth_client?.find((entry: any) => entry.client_type === 3)?.client_id;
  const activity = readFileSync(
    new URL("../native-android/app/src/main/java/com/hangowler/nativebeta/MainActivity.kt", import.meta.url),
    "utf8",
  );
  const configuredClient = activity.match(/private const val GOOGLE_WEB_CLIENT_ID = "([^"]+)"/)?.[1];
  assert.equal(firebase.project_info.project_id, "nightowler-15dd5");
  assert.ok(webClient, "google-services.json must contain a Web OAuth client");
  assert.equal(configuredClient, webClient, "Credential Manager audience must match Firebase's Web OAuth client");
});
