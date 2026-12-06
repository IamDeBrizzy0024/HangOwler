type NativeApkUpdatePlugin = {
  getVersion(): Promise<{ versionCode: number; versionName: string }>;
  installUpdate(options: { url: string; sha256: string }): Promise<{ needsPermission?: boolean }>;
};

declare global {
  interface Window {
    Capacitor?: {
      isNativePlatform?: () => boolean;
      Plugins?: { ApkUpdate?: NativeApkUpdatePlugin };
    };
  }
}

export type AvailableApkUpdate = { versionName: string; versionCode: number; url: string; sha256: string };

const RELEASE_API = "https://api.github.com/repos/IamDeBrizzy0024/HangOwler/releases/latest";

export async function checkNativeApkUpdate(): Promise<AvailableApkUpdate | null> {
  if (!window.Capacitor?.isNativePlatform?.()) return null;
  const plugin = window.Capacitor.Plugins?.ApkUpdate;
  if (!plugin) return null;
  const installed = await plugin.getVersion();
  const response = await fetch(RELEASE_API, { headers: { Accept: "application/vnd.github+json" }, cache: "no-store" });
  if (!response.ok) throw new Error("Could not check for app updates.");
  const release = await response.json() as { assets?: Array<{ name: string; browser_download_url: string }> };
  const metadataAsset = release.assets?.find(asset => asset.name === "update.json");
  if (!metadataAsset) return null;
  const metadataResponse = await fetch(metadataAsset.browser_download_url, { cache: "no-store" });
  if (!metadataResponse.ok) throw new Error("Update information is unavailable.");
  const metadata = await metadataResponse.json() as AvailableApkUpdate;
  if (!Number.isSafeInteger(metadata.versionCode) || metadata.versionCode <= installed.versionCode) return null;
  if (!/^https:\/\//.test(metadata.url) || !/^[a-f0-9]{64}$/i.test(metadata.sha256)) {
    throw new Error("The update information is invalid.");
  }
  return metadata;
}

export async function installNativeApkUpdate(update: AvailableApkUpdate): Promise<boolean> {
  const plugin = window.Capacitor?.Plugins?.ApkUpdate;
  if (!plugin) throw new Error("Native app updates are unavailable in this build.");
  const result = await plugin.installUpdate({ url: update.url, sha256: update.sha256 });
  return Boolean(result.needsPermission);
}