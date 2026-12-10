import { Capacitor, registerPlugin } from "@capacitor/core";
type NativeApkUpdatePlugin = { getVersion(): Promise<{ versionCode: number; versionName: string }>; installUpdate(options: { url: string; sha256: string; networkPolicy: "wifi" | "any" }): Promise<{ needsPermission?: boolean }>; };
const ApkUpdate = registerPlugin<NativeApkUpdatePlugin>("ApkUpdate");
export type AvailableApkUpdate = { versionName: string; versionCode: number; url: string; sha256: string };
// The existing Capacitor APK updater must consume the same NativeBeta feed as the Kotlin updater.
const UPDATE_API = "https://hangowler.iamdebrizzy.workers.dev/api/nativebeta/app-update";
const APK_URL = "https://hangowler.iamdebrizzy.workers.dev/api/nativebeta/app-update/apk";
export async function getInstalledNativeVersion(): Promise<{ versionCode: number; versionName: string }> {
  if (!Capacitor.isNativePlatform()) throw new Error("Native app version is unavailable in this build.");
  return ApkUpdate.getVersion();
}
export async function checkNativeApkUpdate(): Promise<AvailableApkUpdate | null> {
  if (!Capacitor.isNativePlatform()) return null;
  const installed = await ApkUpdate.getVersion();
  const response = await fetch(UPDATE_API, { cache: "no-store" });
  if (response.status === 404) return null;
  if (!response.ok) throw new Error("Could not check for app updates.");
  const metadata = await response.json() as { versionCode?: number; versionName?: string; sha256?: string; sizeBytes?: number };
  if (!Number.isSafeInteger(metadata.versionCode) || !metadata.versionCode || metadata.versionCode <= installed.versionCode) return null;
  if (typeof metadata.versionName !== "string" || !metadata.versionName.trim() || !/^[a-f0-9]{64}$/i.test(metadata.sha256 ?? "") || !Number.isSafeInteger(metadata.sizeBytes) || !metadata.sizeBytes || metadata.sizeBytes <= 0 || metadata.sizeBytes > 1024 * 1024 * 1024) throw new Error("The update information is invalid.");
  return { versionCode: metadata.versionCode, versionName: metadata.versionName, url: APK_URL, sha256: metadata.sha256! };
}
export async function installNativeApkUpdate(update: AvailableApkUpdate, networkPolicy: "wifi" | "any" = "wifi"): Promise<boolean> {
  if (!Capacitor.isNativePlatform()) throw new Error("Native app updates are unavailable in this build.");
  const result = await ApkUpdate.installUpdate({ url: update.url, sha256: update.sha256, networkPolicy });
  return Boolean(result.needsPermission);
}
