import { useEffect, useState } from "react";
import { checkNativeApkUpdate, installNativeApkUpdate, type AvailableApkUpdate } from "../nativeApkUpdater";

export function NativeApkUpdatePrompt() {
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
        if (active) setMessage(error instanceof Error ? error.message : "Update check failed.");
      } finally { if (active) setChecking(false); }
    };
    void check();
    const onVisible = () => { if (document.visibilityState === "visible") void check(); };
    document.addEventListener("visibilitychange", onVisible);
    return () => { active = false; document.removeEventListener("visibilitychange", onVisible); };
  }, []);

  if (!update) return null;
  const install = async () => {
    setMessage("Downloading and verifying update…");
    try {
      const needsPermission = await installNativeApkUpdate(update);
      setMessage(needsPermission
        ? "Allow HangOwler to install unknown apps in Android settings, then tap Install update again."
        : "Android will ask you to confirm the installation.");
    } catch (error) {
      setMessage(error instanceof Error ? error.message : "Could not install update.");
    }
  };
  return (
    <aside className="app-update-prompt" role="status" aria-live="polite">
      <div className="app-update-copy">
        <strong>A new HangOwler version is available</strong>
        <span>Version {update.versionName}</span>
        {message && <span className="app-update-error">{message}</span>}
      </div>
      <div className="app-update-actions">
        <button type="button" className="app-update-later" onClick={() => setUpdate(null)}>Later</button>
        <button type="button" className="app-update-now" onClick={() => void install()}>Install update</button>
      </div>
    </aside>
  );
}