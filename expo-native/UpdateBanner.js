// Over-the-air updates for the Expo shell (JavaScript and assets only).
// expo-updates only activates a fully downloaded update that matches this APK's
// runtime version, so a failed or interrupted download leaves the current app running.
import React from "react";
import { AppState, StyleSheet, Text, TouchableOpacity, View } from "react-native";
import * as Updates from "expo-updates";

async function checkAndDownload() {
  const result = await Updates.checkForUpdateAsync();
  if (result.isAvailable) await Updates.fetchUpdateAsync();
}

export default function UpdateBanner() {
  const { isUpdatePending, isDownloading, downloadError } = Updates.useUpdates();
  const [dismissed, setDismissed] = React.useState(false);
  const [restartFailed, setRestartFailed] = React.useState(false);
  const busy = React.useRef(false);

  const check = React.useCallback(async () => {
    // Disabled in development builds served by Metro.
    if (__DEV__ || !Updates.isEnabled || busy.current) return;
    busy.current = true;
    try {
      await checkAndDownload();
    } catch (error) {
      // Offline or interrupted: retried the next time the app returns to the foreground.
      console.warn("HangOwler update check failed", error);
    } finally {
      busy.current = false;
    }
  }, []);

  React.useEffect(() => {
    check();
    const subscription = AppState.addEventListener("change", (state) => {
      if (state === "active") check();
    });
    return () => subscription.remove();
  }, [check]);

  const restart = async () => {
    setRestartFailed(false);
    try {
      await Updates.reloadAsync();
    } catch {
      setRestartFailed(true);
    }
  };

  let message = null;
  if (isUpdatePending) {
    message = restartFailed
      ? "Couldn't restart. Close and reopen HangOwler."
      : "A HangOwler update is ready.";
  } else if (isDownloading) {
    message = "Downloading update…";
  } else if (downloadError) {
    message = "Update download failed. HangOwler will try again later.";
  }
  if (!message || dismissed) return null;

  return (
    <View style={styles.banner} accessibilityRole="alert">
      <Text style={styles.text}>{message}</Text>
      <TouchableOpacity accessibilityRole="button" onPress={() => setDismissed(true)}>
        <Text style={styles.later}>Later</Text>
      </TouchableOpacity>
      {isUpdatePending && (
        <TouchableOpacity accessibilityRole="button" onPress={restart} style={styles.button}>
          <Text style={styles.buttonText}>Restart</Text>
        </TouchableOpacity>
      )}
    </View>
  );
}

const styles = StyleSheet.create({
  banner: {
    position: "absolute",
    left: 12,
    right: 12,
    bottom: 24,
    zIndex: 4,
    flexDirection: "row",
    alignItems: "center",
    gap: 12,
    padding: 14,
    borderRadius: 12,
    backgroundColor: "#241d36",
  },
  text: { flex: 1, color: "#ffffff", fontSize: 14 },
  later: { color: "#d8d3df", fontSize: 14 },
  button: { paddingHorizontal: 14, paddingVertical: 8, borderRadius: 8, backgroundColor: "#f2a65a" },
  buttonText: { color: "#100d19", fontWeight: "600" },
});
