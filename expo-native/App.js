import React from "react";
import {
  ActivityIndicator,
  BackHandler,
  Platform,
  StatusBar,
  StyleSheet,
  Text,
  TouchableOpacity,
  View,
} from "react-native";
import { WebView } from "react-native-webview";
import UpdateBanner from "./UpdateBanner";

const HANGOWLER_WEB_URL =
  process.env.EXPO_PUBLIC_HANGOWLER_WEB_URL ||
  "https://test-firebase-auth-verification-hangowler.iamdebrizzy.workers.dev";

export default function App() {
  const webView = React.useRef(null);
  const [loading, setLoading] = React.useState(true);
  const [error, setError] = React.useState(null);
  const [canGoBack, setCanGoBack] = React.useState(false);

  React.useEffect(() => {
    if (Platform.OS !== "android") return undefined;

    const subscription = BackHandler.addEventListener(
      "hardwareBackPress",
      () => {
        if (!canGoBack) return false;
        webView.current?.goBack();
        return true;
      },
    );
    return () => subscription.remove();
  }, [canGoBack]);

  const retry = React.useCallback(() => {
    setError(null);
    setLoading(true);
    webView.current?.reload();
  }, []);

  const showError = React.useCallback((description) => {
    setLoading(false);
    setError(description || "Please check your connection and try again.");
  }, []);

  return (
    <View style={styles.root}>
      <StatusBar barStyle="light-content" backgroundColor="#100d19" />
      <WebView
        ref={webView}
        source={{ uri: HANGOWLER_WEB_URL }}
        onLoadStart={() => {
          setLoading(true);
          setError(null);
        }}
        onLoadEnd={() => setLoading(false)}
        onError={(event) =>
          showError(event.nativeEvent.description || "The HangOwler page could not be loaded.")
        }
        onHttpError={(event) => {
          const { statusCode } = event.nativeEvent;
          showError(`HangOwler returned an HTTP error (${statusCode}). Please try again.`);
        }}
        onNavigationStateChange={(navigationState) =>
          setCanGoBack(navigationState.canGoBack)
        }
        javaScriptEnabled
        domStorageEnabled
        sharedCookiesEnabled
        thirdPartyCookiesEnabled
        allowsBackForwardNavigationGestures
        setSupportMultipleWindows={false}
        originWhitelist={["https://*"]}
        style={styles.web}
      />
      {loading && !error && (
        <View style={styles.loading} accessibilityRole="progressbar">
          <ActivityIndicator size="large" color="#f2a65a" />
          <Text style={styles.message}>Loading HangOwler…</Text>
        </View>
      )}
      {error && (
        <View style={styles.error} accessibilityRole="alert">
          <Text style={styles.title}>HangOwler couldn’t load</Text>
          <Text style={styles.message}>{error}</Text>
          <TouchableOpacity
            accessibilityRole="button"
            accessibilityLabel="Retry loading HangOwler"
            onPress={retry}
            style={styles.retryButton}
          >
            <Text style={styles.retryText}>Try again</Text>
          </TouchableOpacity>
        </View>
      )}
      <UpdateBanner />
    </View>
  );
}

const styles = StyleSheet.create({
  root: { flex: 1, backgroundColor: "#100d19" },
  web: { flex: 1, backgroundColor: "#100d19" },
  loading: {
    ...StyleSheet.absoluteFill,
    zIndex: 2,
    alignItems: "center",
    justifyContent: "center",
    backgroundColor: "#100d19",
  },
  error: {
    ...StyleSheet.absoluteFill,
    zIndex: 3,
    alignItems: "center",
    justifyContent: "center",
    padding: 24,
    backgroundColor: "#100d19",
  },
  title: { color: "#ffffff", fontSize: 20, fontWeight: "600", marginBottom: 12 },
  message: { color: "#d8d3df", fontSize: 15, marginTop: 12, textAlign: "center" },
  retryButton: {
    marginTop: 24,
    paddingHorizontal: 24,
    paddingVertical: 12,
    borderRadius: 8,
    backgroundColor: "#f2a65a",
  },
  retryText: { color: "#100d19", fontSize: 16, fontWeight: "600" },
});
