import test from "node:test";
import assert from "node:assert/strict";
import {
  APP_LANGUAGES,
  DEFAULT_APP_LANGUAGE,
  LANGUAGE_LABELS,
  isAppLanguage,
  resolveAppLanguage,
  withLanguageFallback,
} from "../src/language.ts";

test("the shared language registry contains all ten supported languages", () => {
  assert.deepEqual(APP_LANGUAGES, ["en", "sw", "fr", "ar", "pt", "es", "zh-CN", "zh-TW", "ko", "ja"]);
  assert.equal(new Set(APP_LANGUAGES).size, APP_LANGUAGES.length);
  assert.equal(Object.keys(LANGUAGE_LABELS).length, APP_LANGUAGES.length);
});

test("language validation and persisted-value resolution are safe", () => {
  for (const language of APP_LANGUAGES) assert.equal(isAppLanguage(language), true);
  assert.equal(isAppLanguage("zh"), false);
  assert.equal(isAppLanguage(null), false);
  assert.equal(resolveAppLanguage("zh-TW"), "zh-TW");
  assert.equal(resolveAppLanguage("unknown"), DEFAULT_APP_LANGUAGE);
  assert.equal(resolveAppLanguage(null), DEFAULT_APP_LANGUAGE);
});

test("incomplete catalogues fall back to English without undefined entries", () => {
  const catalogue = withLanguageFallback({
    en: { title: "Settings", retry: "Try again" },
    sw: { title: "Mipangilio", retry: "Jaribu tena" },
    ja: { title: "設定", retry: "再試行" },
  });
  assert.equal(catalogue["zh-CN"].title, "Settings");
  assert.equal(catalogue.sw.title, "Mipangilio");
  assert.equal(catalogue.ja.retry, "再試行");
  assert.deepEqual(Object.keys(catalogue).sort(), [...APP_LANGUAGES].sort());
});

test("a catalogue without its fallback language is rejected", () => {
  assert.throws(() => withLanguageFallback({ sw: "Mipangilio" }), /Missing fallback translations/);
});
