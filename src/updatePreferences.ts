export const UPDATE_PREFERENCES_KEY = "hangowler_update_preferences_v1";
export const UPDATE_PREFERENCES_EVENT = "hangowler:update-preferences-changed";

export type UpdatePreferences = {
  autoCheck: boolean;
  network: "wifi" | "any";
  reminder: boolean;
};

const DEFAULT_UPDATE_PREFERENCES: UpdatePreferences = {
  autoCheck: true,
  network: "wifi",
  reminder: true,
};

export function readUpdatePreferences(): UpdatePreferences {
  try {
    const saved = JSON.parse(localStorage.getItem(UPDATE_PREFERENCES_KEY) || "{}") as Partial<UpdatePreferences>;
    return {
      autoCheck: typeof saved.autoCheck === "boolean" ? saved.autoCheck : DEFAULT_UPDATE_PREFERENCES.autoCheck,
      network: saved.network === "wifi" || saved.network === "any" ? saved.network : DEFAULT_UPDATE_PREFERENCES.network,
      reminder: typeof saved.reminder === "boolean" ? saved.reminder : DEFAULT_UPDATE_PREFERENCES.reminder,
    };
  } catch {
    return { ...DEFAULT_UPDATE_PREFERENCES };
  }
}

export function shouldShowUpdateReminders(): boolean {
  return readUpdatePreferences().reminder;
}

export function notifyUpdatePreferencesChanged(): void {
  if (typeof window !== "undefined") window.dispatchEvent(new Event(UPDATE_PREFERENCES_EVENT));
}
