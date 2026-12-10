#!/usr/bin/env bash
# Generates the Capacitor Android project, exactly as the "Generate Android project" step of
# .github/workflows/android-beta-apk.yml does. Run from the repository root.
# It overwrites capacitor.config.ts, so use it only on a throwaway checkout (EAS build or CI).
set -euo pipefail
# Capacitor 7 does not accept --config on cap add/sync; select the beta config for this isolated CI build.
cp capacitor.config.beta.ts capacitor.config.ts
npx cap add android
# With server.url configured, Capacitor may not create its assets directory during add.
# Create it before sync so capacitor.config.json and capacitor.plugins.json can be written.
mkdir -p android/app/src/main/assets
npx cap sync android
echo 'Checking Capacitor discovered the native Firebase Authentication plugin...'
test -s android/app/src/main/assets/capacitor.plugins.json
grep -q 'FirebaseAuthentication' android/app/src/main/assets/capacitor.plugins.json
cat android/app/src/main/assets/capacitor.plugins.json
printf '\next.rgcfaIncludeGoogle = true\next.androidxCredentialsVersion = "1.3.0"\n' >> android/variables.gradle
mkdir -p android/app/src/main/java/com/hangowler/beta android/app/src/main/res/xml
cp android-native/ApkUpdatePlugin.java android/app/src/main/java/com/hangowler/beta/
cp android-native/MainActivity.java android/app/src/main/java/com/hangowler/beta/
cp android-native/HangOwlerPushPlugin.java android/app/src/main/java/com/hangowler/beta/
cp android-native/HangOwlerFirebaseMessagingService.java android/app/src/main/java/com/hangowler/beta/
python3 scripts/create-owl-notification-sound.py android/app/src/main/res/raw/hangowler_owl_hoot.wav
cp android-native/google-services.json android/app/google-services.json
cp android-native/file_paths.xml android/app/src/main/res/xml/
cp -r android-native/res/. android/app/src/main/res/
python3 - <<'PY'
from pathlib import Path
p=Path("android/app/src/main/AndroidManifest.xml")
s=p.read_text()
permissions = """<uses-permission android:name="android.permission.REQUEST_INSTALL_PACKAGES" />
    <uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />
    <uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
    <uses-permission android:name="android.permission.VIBRATE" />
    <uses-permission android:name="android.permission.RECORD_AUDIO" />
    <uses-permission android:name="android.permission.CAMERA" />
    <uses-permission android:name="android.permission.MODIFY_AUDIO_SETTINGS" />
    <uses-permission android:name="android.permission.ACCESS_COARSE_LOCATION" />
    <uses-permission android:name="android.permission.ACCESS_FINE_LOCATION" />
    <uses-feature android:name="android.hardware.microphone" android:required="false" />
    <uses-feature android:name="android.hardware.camera" android:required="false" />
    <uses-feature android:name="android.hardware.camera.front" android:required="false" />
"""
s=s.replace('<application', permissions + '<application', 1)
messaging = """
      <service android:name=".HangOwlerFirebaseMessagingService" android:exported="false">
          <intent-filter><action android:name="com.google.firebase.MESSAGING_EVENT" /></intent-filter>
      </service>
"""
s=s.replace('</application>', messaging+'\n    </application>', 1)
provider = """
        <provider
            android:name="androidx.core.content.FileProvider"
            android:authorities="${applicationId}.fileprovider"
            android:exported="false"
            android:grantUriPermissions="true">
            <meta-data android:name="android.support.FILE_PROVIDER_PATHS" android:resource="@xml/file_paths" />
        </provider>
"""
s=s.replace('</application>', provider+'\n    </application>', 1)
p.write_text(s)
root=Path("android/build.gradle")
root.write_text(root.read_text()+'''\nbuildscript {\n    repositories { google(); mavenCentral() }\n    dependencies { classpath 'com.google.gms:google-services:4.4.2' }\n}\n''')
p=Path("android/app/build.gradle")
s=p.read_text()+'''\n\napply plugin: 'com.google.gms.google-services'\n\ndependencies {\n    implementation platform('com.google.firebase:firebase-bom:33.7.0')\n    implementation 'com.google.firebase:firebase-messaging'\n}\n''' + '''
android {
    defaultConfig {
        versionCode Integer.parseInt(System.getenv("HANGOWLER_VERSION_CODE") ?: "1")
        versionName System.getenv("HANGOWLER_VERSION_NAME") ?: "1.0.0"
    }
    signingConfigs {
        release {
            if (System.getenv("ANDROID_KEYSTORE_FILE") != null) {
                storeFile file(System.getenv("ANDROID_KEYSTORE_FILE"))
                storePassword System.getenv("ANDROID_KEYSTORE_PASSWORD")
                keyAlias System.getenv("ANDROID_KEY_ALIAS")
                keyPassword System.getenv("ANDROID_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            if (System.getenv("ANDROID_KEYSTORE_FILE") != null) signingConfig signingConfigs.release
            minifyEnabled false
        }
    }
}
'''
p.write_text(s)
PY
