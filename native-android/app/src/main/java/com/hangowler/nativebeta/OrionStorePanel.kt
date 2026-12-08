package com.hangowler.nativebeta

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.launch

private enum class OrionUiState { CHECKING, CURRENT, AVAILABLE, NOT_PUBLISHED, DOWNLOADING, PERMISSION, INSTALLER_OPENED, ERROR }

@Composable
fun OrionStorePanel() {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("hangowler_orion_store", android.content.Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    val installed = remember(context) { runCatching { OrionStore.installedVersion(context) }.getOrDefault(0 to "Unknown") }
    var state by remember { mutableStateOf(OrionUiState.CHECKING) }
    var release by remember { mutableStateOf<OrionRelease?>(null) }
    var message by remember { mutableStateOf("Checking the Orion update feed…") }
    var progress by remember { mutableStateOf(0) }
    var wifiOnly by remember { mutableStateOf(prefs.getBoolean("wifi_only", true)) }
    var autoCheck by remember { mutableStateOf(prefs.getBoolean("auto_check", true)) }
    var remindLater by remember { mutableStateOf(prefs.getBoolean("remind_later", true)) }
    var history by remember { mutableStateOf(prefs.getString("history", "") ?: "") }

    val checkForUpdates: () -> Unit = {
        scope.launch {
            state = OrionUiState.CHECKING
            message = "Checking for the latest HangOwler release…"
            try {
                when (val result = OrionStore.check(context)) {
                    is OrionCheck.Available -> {
                        release = result.release
                        state = OrionUiState.AVAILABLE
                        message = "Version ${result.release.versionName} is ready to install."
                    }
                    OrionCheck.Current -> {
                        release = null
                        state = OrionUiState.CURRENT
                        message = "You're using the latest published version."
                    }
                    OrionCheck.NotPublished -> {
                        release = null
                        state = OrionUiState.NOT_PUBLISHED
                        message = "No Android beta release has been published to Orion Store yet."
                    }
                }
            } catch (failure: Exception) {
                state = OrionUiState.ERROR
                message = failure.message ?: "Could not connect to Orion Store. Try again."
            }
        }
    }

    LaunchedEffect(autoCheck) { if (autoCheck) checkForUpdates() }

    Surface(
        color = LocalOwlPalette.current.surface,
        shape = RoundedCornerShape(22.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, LocalOwlPalette.current.line)
    ) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(color = LocalOwlPalette.current.lilac, shape = RoundedCornerShape(15.dp)) {
                    Text("O", Modifier.padding(horizontal = 15.dp, vertical = 11.dp), color = LocalOwlPalette.current.deepPurple, fontSize = 22.sp, fontWeight = FontWeight.Black)
                }
                Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Orion Store", color = LocalOwlPalette.current.ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("HangOwler Android updates", color = LocalOwlPalette.current.muted, fontSize = 11.sp)
                }
                Surface(color = LocalOwlPalette.current.lilac, shape = CircleShape) {
                    Text("v${installed.second}", Modifier.padding(horizontal = 10.dp, vertical = 6.dp), color = LocalOwlPalette.current.deepPurple, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
            Surface(color = LocalOwlPalette.current.canvas, shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(when (state) {
                            OrionUiState.CHECKING -> "Checking updates"
                            OrionUiState.CURRENT -> "You're up to date"
                            OrionUiState.AVAILABLE -> "Update available"
                            OrionUiState.NOT_PUBLISHED -> "Waiting for a release"
                            OrionUiState.DOWNLOADING -> "Downloading update"
                            OrionUiState.PERMISSION -> "Installation permission needed"
                            OrionUiState.INSTALLER_OPENED -> "Android installer opened"
                            OrionUiState.ERROR -> "Update check failed"
                        }, Modifier.weight(1f), color = LocalOwlPalette.current.ink, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        if (state == OrionUiState.CHECKING || state == OrionUiState.DOWNLOADING) {
                            CircularProgressIndicator(modifier = Modifier.height(22.dp), strokeWidth = 2.dp)
                        }
                    }
                    Text(message, color = LocalOwlPalette.current.muted, fontSize = 12.sp)
                    if (state == OrionUiState.DOWNLOADING) {
                        LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
                        Text("$progress%", color = LocalOwlPalette.current.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    release?.let { update ->
                        Text("Latest version  ·  ${update.versionName} (${update.versionCode})", color = LocalOwlPalette.current.ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        if (update.releaseNotes.isNotBlank()) Text(update.releaseNotes, color = LocalOwlPalette.current.muted, fontSize = 11.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = checkForUpdates, enabled = state != OrionUiState.CHECKING && state != OrionUiState.DOWNLOADING) {
                            Text("Check again")
                        }
                        if (state == OrionUiState.AVAILABLE || state == OrionUiState.PERMISSION) {
                            Button(onClick = {
                                val next = release ?: return@Button
                                if (!OrionStore.canInstallPackages(context)) {
                                    OrionStore.requestInstallPermission(context)
                                    state = OrionUiState.PERMISSION
                                    message = "Allow HangOwler to install updates, then return here and tap Install update."
                                } else {
                                    scope.launch {
                                        state = OrionUiState.DOWNLOADING
                                        progress = 0
                                        message = "Downloading and verifying the signed APK…"
                                        try {
                                            OrionStore.downloadAndInstall(context, next, wifiOnly) { value -> android.os.Handler(android.os.Looper.getMainLooper()).post { progress = value } }
                                            val previous = history.lines().filter { it.isNotBlank() }
                                            history = (listOf("v${next.versionName} · APK verified; installer opened") + previous).take(8).joinToString("\n")
                                            prefs.edit().putString("history", history).apply()
                                            message = "APK verified. Finish the update in Android's installer."
                                            state = OrionUiState.INSTALLER_OPENED
                                        } catch (failure: Exception) {
                                            state = OrionUiState.ERROR
                                            message = failure.message ?: "The update could not be installed."
                                        }
                                    }
                                }
                            }, colors = ButtonDefaults.buttonColors(containerColor = LocalOwlPalette.current.primary)) {
                                Text(if (state == OrionUiState.PERMISSION) "Install update" else "Update now")
                            }
                        }
                    }
                }
            }
            Text("Update preferences", color = LocalOwlPalette.current.ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            OrionPreferenceRow("Automatic update checks", "Check when this store opens", autoCheck) {
                autoCheck = it; prefs.edit().putBoolean("auto_check", it).apply()
                if (it) checkForUpdates()
            }
            OrionPreferenceRow("Wi-Fi only downloads", "Avoid using mobile data for APK downloads", wifiOnly) {
                wifiOnly = it; prefs.edit().putBoolean("wifi_only", it).apply()
            }
            OrionPreferenceRow("Update reminders", "Keep update reminders enabled on this device", remindLater) {
                remindLater = it; prefs.edit().putBoolean("remind_later", it).apply()
            }
            Spacer(Modifier.height(2.dp))
            Text("Recent update activity", color = LocalOwlPalette.current.ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(if (history.isBlank()) "No update installations recorded on this device yet." else history,
                color = LocalOwlPalette.current.muted, fontSize = 11.sp)
            Text("APK integrity is checked with SHA-256 before Android receives the installer request. Android verifies package identity and signing compatibility during installation.",
                color = LocalOwlPalette.current.muted, fontSize = 10.sp)
        }
    }
}

@Composable
private fun OrionPreferenceRow(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = LocalOwlPalette.current.ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text(detail, color = LocalOwlPalette.current.muted, fontSize = 10.sp)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
