import React from "react";
import ReactDOM from "react-dom/client";
import { HangOwlerApp } from "./components/HangOwlerApp";
import { AppUpdatePrompt } from "./components/AppUpdatePrompt";
import { NativeApkUpdatePrompt } from "./components/NativeApkUpdatePrompt";
import "./styles/hangowler.css";

class AppErrorBoundary extends React.Component<
  React.PropsWithChildren,
  { error: Error | null }
> {
  state = { error: null as Error | null };

  static getDerivedStateFromError(error: Error) {
    return { error };
  }

  componentDidCatch(error: Error, info: React.ErrorInfo) {
    console.error("HangOwler render failed", error, info.componentStack);
  }

  render() {
    if (this.state.error) {
      return (
        <main
          role="alert"
          style={{
            minHeight: "100dvh",
            padding: "32px 20px",
            display: "grid",
            alignContent: "center",
            gap: "14px",
            background: "#0b0e14",
            color: "#f4f5fb",
            fontFamily: "system-ui, sans-serif",
          }}
        >
          <div style={{ fontSize: "42px" }} aria-hidden="true">🦉</div>
          <h1 style={{ margin: 0 }}>HangOwler couldn't open</h1>
          <p style={{ margin: 0, color: "#c5cada" }}>
            Sign-in may have completed, but the app encountered an error while opening.
            Your account and conversations have not been deleted.
          </p>
          <pre style={{ whiteSpace: "pre-wrap", overflowWrap: "anywhere", padding: "12px", borderRadius: "10px", background: "#171d29", color: "#ffd2d2" }}>
            {this.state.error.message || "Unknown app error"}
          </pre>
          <button
            type="button"
            onClick={() => window.location.reload()}
            style={{ padding: "13px 16px", border: 0, borderRadius: "10px", background: "#655cf5", color: "white", fontWeight: 700 }}
          >
            Reload HangOwler
          </button>
        </main>
      );
    }
    return this.props.children;
  }
}

if ("serviceWorker" in navigator) {
  window.addEventListener("load", () => {
    navigator.serviceWorker.register("/sw.js").catch(() => {
      // The app remains usable when service workers are unavailable.
    });
  });
}


const root = document.getElementById("root");
if (!root) throw new Error("HangOwler root element was not found.");

ReactDOM.createRoot(root).render(
  <React.StrictMode>
    <AppErrorBoundary>
      <>
        <HangOwlerApp />
        <AppUpdatePrompt />
        <NativeApkUpdatePrompt />
      </>
    </AppErrorBoundary>
  </React.StrictMode>
);
