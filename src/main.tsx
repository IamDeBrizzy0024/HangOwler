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


class LaunchSplash extends React.Component<{}, { leaving: boolean; visible: boolean }> {
  state = { leaving: false, visible: true };
  private leaveTimer?: number;
  private removeTimer?: number;

  componentDidMount() {
    this.leaveTimer = window.setTimeout(() => this.setState({ leaving: true }), 850);
    this.removeTimer = window.setTimeout(() => this.setState({ visible: false }), 1320);
  }

  componentWillUnmount() {
    if (this.leaveTimer !== undefined) window.clearTimeout(this.leaveTimer);
    if (this.removeTimer !== undefined) window.clearTimeout(this.removeTimer);
  }

  render() {
    if (!this.state.visible) return null;
    return (
      <div className={`hangowler-launch-splash${this.state.leaving ? " is-leaving" : ""}`} aria-label="Opening HangOwler" role="status">
        <style>{`
          .hangowler-launch-splash{position:fixed;inset:0;z-index:99999;display:grid;place-items:center;background:radial-gradient(ellipse at 50% 42%,#145c56 0%,#073b39 42%,#041f24 100%);color:#fff;opacity:1;transition:opacity .46s ease,visibility .46s ease}
          .hangowler-launch-splash.is-leaving{opacity:0;visibility:hidden;pointer-events:none}
          .hangowler-launch-brand{display:flex;flex-direction:column;align-items:center;gap:15px;animation:hangowler-brand-in .72s cubic-bezier(.2,.8,.2,1) both}
          .hangowler-launch-mark{width:82px;height:82px;border-radius:27px;display:grid;place-items:center;background:rgba(255,255,255,.12);border:1px solid rgba(255,255,255,.22);box-shadow:0 16px 48px rgba(0,0,0,.2);font-size:43px;animation:hangowler-mark-pop .8s cubic-bezier(.2,1.35,.4,1) both}
          .hangowler-launch-name{font:800 27px/1.1 system-ui,sans-serif;letter-spacing:.4px}
          .hangowler-launch-tag{font:500 12px/1.4 system-ui,sans-serif;letter-spacing:2.4px;text-transform:uppercase;color:rgba(255,255,255,.68)}
          .hangowler-launch-loader{display:flex;gap:6px;margin-top:9px}
          .hangowler-launch-loader i{width:5px;height:5px;border-radius:50%;background:#b8eee1;animation:hangowler-dot 1s ease-in-out infinite}
          .hangowler-launch-loader i:nth-child(2){animation-delay:.14s}.hangowler-launch-loader i:nth-child(3){animation-delay:.28s}
          @keyframes hangowler-brand-in{from{opacity:0;transform:translateY(13px)}to{opacity:1;transform:translateY(0)}}
          @keyframes hangowler-mark-pop{0%{transform:scale(.72) rotate(-9deg)}70%{transform:scale(1.07) rotate(2deg)}100%{transform:scale(1) rotate(0)}}
          @keyframes hangowler-dot{0%,60%,100%{opacity:.35;transform:translateY(0)}30%{opacity:1;transform:translateY(-5px)}}
          @media(prefers-reduced-motion:reduce){.hangowler-launch-brand,.hangowler-launch-mark,.hangowler-launch-loader i{animation:none}.hangowler-launch-splash{transition:none}}
        `}</style>
        <div className="hangowler-launch-brand">
          <div className="hangowler-launch-mark" aria-hidden="true">🦉</div>
          <div className="hangowler-launch-name">HangOwler</div>
          <div className="hangowler-launch-tag">Stay close to your people</div>
          <div className="hangowler-launch-loader" aria-hidden="true"><i/><i/><i/></div>
        </div>
      </div>
    );
  }
}

const root = document.getElementById("root");
if (!root) throw new Error("HangOwler root element was not found.");

ReactDOM.createRoot(root).render(
  <React.StrictMode>
    <AppErrorBoundary>
      <>
        <><LaunchSplash /><HangOwlerApp /></>
        <AppUpdatePrompt />
        <NativeApkUpdatePrompt />
      </>
    </AppErrorBoundary>
  </React.StrictMode>
);
