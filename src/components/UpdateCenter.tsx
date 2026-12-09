import { useCallback, useEffect, useState } from "react";
import { Capacitor } from "@capacitor/core";
import { checkForAppUpdate } from "../appUpdate";
import { checkNativeApkUpdate, getInstalledNativeVersion, installNativeApkUpdate, type AvailableApkUpdate } from "../nativeApkUpdater";
import { currentUpdateCenterText, currentUpdateText } from "../updateText";

type Props = { onBack: () => void };
type Status = "idle" | "checking" | "current" | "available" | "error" | "downloading" | "permission" | "confirm";

const PREF_KEY = "hangowler_update_preferences_v1";

export function UpdateCenter({ onBack }: Props) {
  const t = currentUpdateText();
  const labels = currentUpdateCenterText();
  const native = Capacitor.isNativePlatform();
  const [version, setVersion] = useState(native ? labels.readingVersion : (typeof __BUILD_ID__ === "string" ? __BUILD_ID__ : labels.webBuild);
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
    if (native) void getInstalledNativeVersion().then(v => setVersion(v.versionName + " (" + v.versionCode + ")")).catch(() => setVersion(labels.unavailableVersion));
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
      const needsPermission = await installNativeApkUpdate(update, network);
      setStatus(needsPermission ? "permission" : "confirm");
    } catch { setStatus("error"); }
  };

  const statusText = status === "checking" ? t.checking
    : status === "current" ? t.upToDate
    : status === "available" ? t.found
    : status === "downloading" ? t.downloading
    : status === "permission" ? t.allowInstall
    : status === "confirm" ? t.confirmInstall
    : status === "error" ? t.failed : labels.idleStatus;

  return <div className="settings-content update-center">
    <button type="button" className="settings-back" onClick={onBack}>‹ <span>{t.settingsTitle}</span></button>
    <section className="settings-card update-hero">
      <div className="update-app-mark" aria-hidden="true">H</div>
      <div className="update-app-copy"><h2>HangOwler</h2><p>{status === "available" ? labels.newerVersionAvailable : status === "current" ? labels.appUpToDate : labels.keepAppCurrent}</p></div>
      <span className={"update-status-pill " + (status === "current" ? "is-current" : status === "available" ? "is-available" : "")}>{status === "current" ? "labels.upToDateStatus" : status === "available" ? labels.updateAvailableStatus : " "}</span>
      <div className="update-version-row"><span>{labels.installedVersion}</span><strong>{version}</strong></div>
      {update && <div className="update-version-row"><span>{labels.latestVersion}</span><strong>{update.versionName}</strong></div>}
      <p className="update-status-message" role="status" aria-live="polite">{statusText}</p>
      <div className="update-primary-actions">
        <button type="button" className="settings-update-check" disabled={status === "checking" || status === "downloading"} onClick={() => void check()}>{status === "checking" ? t.checking : t.check}</button>
        {status === "available" && <button type="button" className="settings-update-install" onClick={() => void install()}>{t.now}</button>}
        {status === "permission" && <button type="button" className="settings-update-install" onClick={() => void install()}>{t.install}</button>}
      </div>
    </section>
    <section className="settings-card">
      <div className="settings-card-heading"><span className="settings-card-icon">⚙</span><div><h2>{labels.preferencesTitle}</h2><p>{labels.preferencesBody}</p></div></div>
      <div className="settings-option"><div><strong>{labels.automaticChecks}</strong><small>{labels.automaticChecksHint}</small></div><label className="settings-switch"><input type="checkbox" checked={autoCheck} onChange={e => savePrefs({ autoCheck: e.target.checked, network, reminder })}/><span/></label></div>
      <div className="settings-option"><div><strong>{labels.downloadUsing}</strong><small>{network === "wifi" ? labels.wifiOnlyPreference : labels.wifiMobilePreference}</small></div><select aria-label={labels.downloadUsing} value={network} onChange={e => savePrefs({ autoCheck, network: e.target.value as "wifi" | "any", reminder })}><option value="wifi">{labels.wifiOnly}</option><option value="any">{labels.wifiMobile}</option></select></div>
      <div className="settings-option"><div><strong>{labels.reminders}</strong><small>{labels.remindersHint}</small></div><label className="settings-switch"><input type="checkbox" checked={reminder} onChange={e => savePrefs({ autoCheck, network, reminder: e.target.checked })}/><span/></label></div>
      <p className="settings-footnote">{labels.networkFootnote}</p>
    </section>
    <section className="settings-card">
      <div className="settings-card-heading"><span className="settings-card-icon">↻</span><div><h2>{labels.releaseHistory}</h2><p>{labels.releaseHistoryBody}</p></div></div>
      <div className="update-history-row"><strong>{version}</strong><span>{labels.installedVersion}</span></div>
    </section>
  </div>;
}
