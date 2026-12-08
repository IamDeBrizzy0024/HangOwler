import { useCallback, useEffect, useState } from "react";
import { Capacitor } from "@capacitor/core";
import { checkForAppUpdate } from "../appUpdate";
import { checkNativeApkUpdate, getInstalledNativeVersion, installNativeApkUpdate, type AvailableApkUpdate } from "../nativeApkUpdater";
import { currentUpdateText } from "../updateText";

type Props = { onBack: () => void };
type Status = "idle" | "checking" | "current" | "available" | "error" | "downloading" | "permission" | "confirm";

const PREF_KEY = "hangowler_update_preferences_v1";

export function UpdateCenter({ onBack }: Props) {
  const t = currentUpdateText();
  const native = Capacitor.isNativePlatform();
  const [version, setVersion] = useState(native ? "Reading…" : (typeof __BUILD_ID__ === "string" ? __BUILD_ID__ : "Web build"));
  const [update, setUpdate] = useState<AvailableApkUpdate | null>(null);
  const [status, setStatus] = useState<Status>("idle");
  const [autoCheck, setAutoCheck] = useState(true);
  const [network, setNetwork] = useState<"wifi" | "any">("wifi");
  const [reminder, setReminder] = useState(true);

  useEffect(() => {
    try {
      const saved = JSON.parse(localStorage.getItem(PREF_KEY) || "{}") as { autoCheck?: boolean; network?: "wifi" | "any"; reminder?: boolean };
      if (typeof saved.autoCheck === "boolean") setAutoCheck(saved.autoCheck);
      if (saved.network === "wifi" || saved.network === "any") setNetwork(saved.network);
      if (typeof saved.reminder === "boolean") setReminder(saved.reminder);
    } catch { /* use safe defaults */ }
    if (native) void getInstalledNativeVersion().then(v => setVersion(v.versionName + " (" + v.versionCode + ")")).catch(() => setVersion("Unavailable"));
  }, [native]);

  const savePrefs = (next: { autoCheck: boolean; network: "wifi" | "any"; reminder: boolean }) => {
    setAutoCheck(next.autoCheck); setNetwork(next.network); setReminder(next.reminder);
    try { localStorage.setItem(PREF_KEY, JSON.stringify(next)); } catch { /* storage may be unavailable */ }
  };

  const check = useCallback(async () => {
    setStatus("checking");
    try {
      if (native) {
        const found = await checkNativeApkUpdate();
        setUpdate(found);
        setStatus(found ? "available" : "current");
      } else {
        const result = await checkForAppUpdate();
        setStatus(result);
      }
    } catch { setStatus("error"); }
  }, [native]);

  useEffect(() => {
    if (autoCheck) void check();
  }, [autoCheck, check]);

  const install = async () => {
    if (!update) {
      if (!native && status === "available") window.location.reload();
      return;
    }
    setStatus("downloading");
    try {
      const needsPermission = await installNativeApkUpdate(update);
      setStatus(needsPermission ? "permission" : "confirm");
    } catch { setStatus("error"); }
  };

  const statusText = status === "checking" ? t.checking
    : status === "current" ? t.upToDate
    : status === "available" ? t.found
    : status === "downloading" ? t.downloading
    : status === "permission" ? t.allowInstall
    : status === "confirm" ? t.confirmInstall
    : status === "error" ? t.failed : "Check for updates to see whether a new release is available.";

  return <div className="settings-content update-center">
    <button type="button" className="settings-back" onClick={onBack}>‹ <span>{t.settingsTitle}</span></button>
    <section className="settings-card update-hero">
      <div className="update-app-mark" aria-hidden="true">H</div>
      <div className="update-app-copy"><h2>HangOwler</h2><p>{status === "available" ? "A newer version is available" : status === "current" ? "Your app is up to date" : "Keep your HangOwler app current"}</p></div>
      <span className={"update-status-pill " + (status === "current" ? "is-current" : status === "available" ? "is-available" : "")}>{status === "current" ? "Up to date" : status === "available" ? "Update available" : " "}</span>
      <div className="update-version-row"><span>Installed version</span><strong>{version}</strong></div>
      {update && <div className="update-version-row"><span>Latest version</span><strong>{update.versionName}</strong></div>}
      <p className="update-status-message" role="status" aria-live="polite">{statusText}</p>
      <div className="update-primary-actions">
        <button type="button" className="settings-update-check" disabled={status === "checking" || status === "downloading"} onClick={() => void check()}>{status === "checking" ? t.checking : t.check}</button>
        {status === "available" && <button type="button" className="settings-update-install" onClick={() => void install()}>{t.now}</button>}
        {status === "permission" && <button type="button" className="settings-update-install" onClick={() => void install()}>{t.install}</button>}
      </div>
    </section>
    <section className="settings-card">
      <div className="settings-card-heading"><span className="settings-card-icon">⚙</span><div><h2>Update preferences</h2><p>Choose how HangOwler checks for updates</p></div></div>
      <div className="settings-option"><div><strong>Automatic update checks</strong><small>Check when the Update Center opens</small></div><label className="settings-switch"><input type="checkbox" checked={autoCheck} onChange={e => savePrefs({ autoCheck: e.target.checked, network, reminder })}/><span/></label></div>
      <div className="settings-option"><div><strong>Download using</strong><small>{network === "wifi" ? "Wi-Fi only preference" : "Wi-Fi or mobile data preference"}</small></div><select aria-label="Download network preference" value={network} onChange={e => savePrefs({ autoCheck, network: e.target.value as "wifi" | "any", reminder })}><option value="wifi">Wi-Fi only</option><option value="any">Wi-Fi + Mobile</option></select></div>
      <div className="settings-option"><div><strong>Update reminders</strong><small>Show available update reminders</small></div><label className="settings-switch"><input type="checkbox" checked={reminder} onChange={e => savePrefs({ autoCheck, network, reminder: e.target.checked })}/><span/></label></div>
      <p className="settings-footnote">Network preference is saved on this device. Wi-Fi-only enforcement during APK downloads requires the native updater update and is not yet active in this build.</p>
    </section>
    <section className="settings-card">
      <div className="settings-card-heading"><span className="settings-card-icon">↻</span><div><h2>Release history</h2><p>Release notes appear here when published with an update.</p></div></div>
      <div className="update-history-row"><strong>{version}</strong><span>Installed version</span></div>
    </section>
  </div>;
}
