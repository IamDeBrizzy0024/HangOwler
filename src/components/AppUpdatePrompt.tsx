import { useCallback, useEffect, useState } from "react";
import { APP_UPDATE_EVENT, checkForAppUpdate } from "../appUpdate";
import { currentUpdateText } from "../updateText";
import { shouldShowUpdateReminders, UPDATE_PREFERENCES_EVENT } from "../updatePreferences";

export function AppUpdatePrompt() {
  const t = currentUpdateText();
  const [stale, setStale] = useState(false);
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
      if (active && shouldShowUpdateReminders() && reg.waiting && navigator.serviceWorker.controller) {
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
    }).catch(() => setError(t.unavailable));

    const onControllerChange = () => {
      if (active && applying) window.location.reload();
    };
    navigator.serviceWorker.addEventListener("controllerchange", onControllerChange);

    const checkForUpdates = () => {
      if (shouldShowUpdateReminders() && document.visibilityState === "visible") { current?.update().catch(() => {}); void checkForAppUpdate(); }
    };
    const onCheck = (event: Event) => {
      if (shouldShowUpdateReminders() && (event as CustomEvent<{ available?: boolean }>).detail?.available) { setStale(true); setDismissed(false); }
    };
    const onPreferencesChanged = () => {
      if (!shouldShowUpdateReminders()) {
        setStale(false);
        setUpdateReady(false);
        setDismissed(true);
        return;
      }
      if (current) showIfWaiting(current);
      checkForUpdates();
    };
    window.addEventListener(APP_UPDATE_EVENT, onCheck);
    window.addEventListener(UPDATE_PREFERENCES_EVENT, onPreferencesChanged);
    checkForUpdates();
    const onVisible = () => checkForUpdates();
    document.addEventListener("visibilitychange", onVisible);
    const interval = window.setInterval(checkForUpdates, 60 * 60 * 1000);

    return () => {
      active = false;
      window.removeEventListener(APP_UPDATE_EVENT, onCheck);
      window.removeEventListener(UPDATE_PREFERENCES_EVENT, onPreferencesChanged);
      window.clearInterval(interval);
      document.removeEventListener("visibilitychange", onVisible);
      navigator.serviceWorker.removeEventListener("controllerchange", onControllerChange);
    };
  }, [applying]);

  const applyUpdate = useCallback(() => {
    const waiting = registration?.waiting;
    if (!waiting) {
      // No waiting worker (e.g. only the bundle changed): a plain reload fetches the new shell (navigations are network-first).
      if (stale) { setApplying(true); window.location.reload(); return; }
      setError(t.noLongerAvailable);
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
  }, [registration, stale, t]);

  if ((!updateReady && !stale) || dismissed) return null;

  return (
    <aside className="app-update-prompt" role="status" aria-live="polite">
      <div className="app-update-copy">
        <strong>{t.ready}</strong>
        <span>{t.readyBody}</span>
        {error && <span className="app-update-error">{error}</span>}
      </div>
      <div className="app-update-actions">
        <button type="button" className="app-update-later" onClick={() => setDismissed(true)} disabled={applying}>{t.later}</button>
        <button type="button" className="app-update-now" onClick={applyUpdate} disabled={applying}>
          {applying ? t.updating : t.now}
        </button>
      </div>
    </aside>
  );
}
