import { useCallback, useEffect, useState } from "react";

export function AppUpdatePrompt() {
  const [registration, setRegistration] = useState<ServiceWorkerRegistration | null>(null);
  const [updateReady, setUpdateReady] = useState(false);
  const [applying, setApplying] = useState(false);
  const [error, setError] = useState("");
  const [dismissed, setDismissed] = useState(false);

  useEffect(() => {
    if (!("serviceWorker" in navigator)) return;
    let active = true;
    let current: ServiceWorkerRegistration | null = null;

    const showIfWaiting = (reg: ServiceWorkerRegistration) => {
      if (active && reg.waiting && navigator.serviceWorker.controller) {
        setRegistration(reg);
        setUpdateReady(true);
        setDismissed(false);
      }
    };

    const watch = (reg: ServiceWorkerRegistration) => {
      current = reg;
      if (!active) return;
      setRegistration(reg);
      showIfWaiting(reg);
      reg.addEventListener("updatefound", () => {
        const installing = reg.installing;
        if (!installing) return;
        installing.addEventListener("statechange", () => {
          if (installing.state === "installed") showIfWaiting(reg);
        });
      });
    };

    navigator.serviceWorker.register("/sw.js").then((reg) => {
      if (active) watch(reg);
    }).catch(() => setError("Update checks are temporarily unavailable."));

    const onControllerChange = () => {
      if (active && applying) window.location.reload();
    };
    navigator.serviceWorker.addEventListener("controllerchange", onControllerChange);

    const checkForUpdates = () => {
      if (document.visibilityState === "visible") current?.update().catch(() => {});
    };
    const onVisible = () => checkForUpdates();
    document.addEventListener("visibilitychange", onVisible);
    const interval = window.setInterval(checkForUpdates, 60 * 60 * 1000);

    return () => {
      active = false;
      window.clearInterval(interval);
      document.removeEventListener("visibilitychange", onVisible);
      navigator.serviceWorker.removeEventListener("controllerchange", onControllerChange);
    };
  }, [applying]);

  const applyUpdate = useCallback(() => {
    const waiting = registration?.waiting;
    if (!waiting) {
      setError("The update is no longer available. Please check again.");
      setUpdateReady(false);
      return;
    }
    setApplying(true);
    setError("");
    waiting.postMessage({ type: "HANGOWLER_SKIP_WAITING" });
    window.setTimeout(() => {
      if (navigator.serviceWorker.controller?.scriptURL === waiting.scriptURL) {
        window.location.reload();
      }
    }, 8000);
  }, [registration]);

  if (!updateReady || dismissed) return null;

  return (
    <aside className="app-update-prompt" role="status" aria-live="polite">
      <div className="app-update-copy">
        <strong>A new HangOwler update is ready</strong>
        <span>Update now to get the latest improvements.</span>
        {error && <span className="app-update-error">{error}</span>}
      </div>
      <div className="app-update-actions">
        <button type="button" className="app-update-later" onClick={() => setDismissed(true)} disabled={applying}>Later</button>
        <button type="button" className="app-update-now" onClick={applyUpdate} disabled={applying}>
          {applying ? "Updating…" : "Update now"}
        </button>
      </div>
    </aside>
  );
}
