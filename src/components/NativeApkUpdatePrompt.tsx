import { useEffect, useState } from "react";
import { currentUpdateText } from "../updateText";
import { checkNativeApkUpdate, installNativeApkUpdate, type AvailableApkUpdate } from "../nativeApkUpdater";

export function NativeApkUpdatePrompt() {
  const t = currentUpdateText();
  const [update, setUpdate] = useState<AvailableApkUpdate | null>(null);
  const [message, setMessage] = useState("");
  const [checking, setChecking] = useState(false);

  useEffect(() => {
    let active = true;
    const check = async () => {
      if (checking) return;
      setChecking(true);
      try {
        const available = await checkNativeApkUpdate();
        if (active && available) setUpdate(available);
      } catch (error) {
        if (active) setMessage(error instanceof Error ? error.message : t.checkFailed);
      } finally { if (active) setChecking(false); }
    };
    void check();
    const onVisible = () => { if (document.visibilityState === "visible") void check(); };
    document.addEventListener("visibilitychange", onVisible);
    return () => { active = false; document.removeEventListener("visibilitychange", onVisible); };
  }, []);

  if (!update) return null;
  const install = async () => {
    setMessage(t.downloading);
    try {
      const needsPermission = await installNativeApkUpdate(update);
      setMessage(needsPermission
        ? t.allowInstall
        : t.confirmInstall);
    } catch (error) {
      setMessage(error instanceof Error ? error.message : t.couldNotInstall);
    }
  };
  return (
    <aside className="app-update-prompt" role="status" aria-live="polite">
      <div className="app-update-copy">
        <strong>{t.nativeTitle}</strong>
        <span>{t.version} {update.versionName}</span>
        {message && <span className="app-update-error">{message}</span>}
      </div>
      <div className="app-update-actions">
        <button type="button" className="app-update-later" onClick={() => setUpdate(null)}>{t.later}</button>
        <button type="button" className="app-update-now" onClick={() => void install()}>{t.install}</button>
      </div>
    </aside>
  );
}