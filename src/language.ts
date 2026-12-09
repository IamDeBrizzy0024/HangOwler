/**
 * Shared runtime language identifiers for HangOwler.
 *
 * Keep this list as the single source of truth for language selection,
 * persisted language validation, and translation catalogue coverage.
 */
export const APP_LANGUAGES = [
  "en",
  "sw",
  "fr",
  "ar",
  "pt",
  "es",
  "zh-CN",
  "zh-TW",
  "ko",
  "ja",
] as const;

export type AppLanguage = (typeof APP_LANGUAGES)[number];

export const LANGUAGE_LABELS: Record<AppLanguage, string> = {
  en: "English",
  sw: "Kiswahili",
  fr: "Français",
  ar: "العربية",
  pt: "Português",
  es: "Español",
  "zh-CN": "简体中文",
  "zh-TW": "繁體中文（台灣）",
  ko: "한국어",
  ja: "日本語",
};

export const DEFAULT_APP_LANGUAGE: AppLanguage = "en";

export function isAppLanguage(value: unknown): value is AppLanguage {
  return typeof value === "string" && (APP_LANGUAGES as readonly string[]).includes(value);
}

export function resolveAppLanguage(value: unknown): AppLanguage {
  return isAppLanguage(value) ? value : DEFAULT_APP_LANGUAGE;
}

/**
 * Fill temporarily untranslated catalogues with English values so switching
 * languages never produces missing labels or undefined UI text.
 * Catalogues can replace each fallback as translations are completed.
 */
export function withLanguageFallback<T>(
  translations: Partial<Record<AppLanguage, T>>,
  fallbackLanguage: AppLanguage = DEFAULT_APP_LANGUAGE,
): Record<AppLanguage, T> {
  const fallback = translations[fallbackLanguage];
  if (fallback === undefined) {
    throw new Error(`Missing fallback translations for ${fallbackLanguage}`);
  }

  return Object.fromEntries(
    APP_LANGUAGES.map((language) => [language, translations[language] ?? fallback]),
  ) as Record<AppLanguage, T>;
}
