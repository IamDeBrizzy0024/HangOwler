import React from "react";
import { ActivityIndicator, BackHandler, Platform, StatusBar, StyleSheet, View } from "react-native";
import { WebView } from "react-native-webview";

const HANGOWLER_WEB_URL =
  process.env.EXPO_PUBLIC_HANGOWLER_WEB_URL ||
  "https://test-firebase-auth-verification-hangowler.iamdebrizzy.workers.dev";

export default function App() {
  const webView = React.useRef(null);
  const [loading, setLoading] = React.useState(true);

  React.useEffect(() => {
    if (Platform.OS !== "android") return;
    const subscription = BackHandler.addEventListener("hardwareBackPress", () => {
      webView.current?.goBack();
      return true;
    });
    return () => subscription.remove();
  }, []);

  return (
    <View style={styles.root}>
      <StatusBar barStyle="light-content" backgroundColor="#100d19" />
      {loading && <View style={styles.loading}><ActivityIndicator size="large" color="#f2a65a" /></View>}
      <WebView
        ref={webView}
        source={{ uri: HANGOWLER_WEB_URL }}
        onLoadEnd={() => setLoading(false)}
        javaScriptEnabled
        domStorageEnabled
        sharedCookiesEnabled
        thirdPartyCookiesEnabled
        allowsBackForwardNavigationGestures
        setSupportMultipleWindows={false}
        originWhitelist={["https://*"]}
        style={styles.web}
      />
    </View>
  );
}

const styles = StyleSheet.create({
  root: { flex: 1, backgroundColor: "#100d19" },
  web: { flex: 1, backgroundColor: "#100d19" },
  loading: { ...StyleSheet.absoluteFillObject, zIndex: 2, alignItems: "center", justifyContent: "center", backgroundColor: "#100d19" }
});
