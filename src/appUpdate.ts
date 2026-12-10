// In-app update checks for the web/PWA build. A deploy is detected two ways:
//  1. /version.json (never cached) carries the build id; if it differs from the id compiled into this bundle
//     the running copy is stale.
//  2. The service worker is re-fetched (its bytes change every build), which installs the new shell in the
//     background and leaves it "waiting" until the person taps Update now.
export const APP_UPDATE_EVENT = "hangowler:update-check";
export type UpdateCheckResult = "current" | "available" | "error";

export async function checkForAppUpdate(): Promise<UpdateCheckResult> {
  try {
    const registration = "serviceWorker" in navigator ? await navigator.serviceWorker.getRegistration() : undefined;
    await registration?.update().catch(() => undefined);
    const response = await fetch(`/version.json?ts=${Date.now()}`, { cache: "no-store" });
    if (!response.ok) return registration?.waiting ? "available" : "error";
    const remote = (await response.json()) as { id?: string };
    const stale = typeof remote.id === "string" && typeof __BUILD_ID__ === "string" && remote.id !== __BUILD_ID__;
    const available = stale || Boolean(registration?.waiting);
    window.dispatchEvent(new CustomEvent(APP_UPDATE_EVENT, { detail: { available } }));
    return available ? "available" : "current";
  } catch {
    return "error";
  }
}
