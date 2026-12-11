import test from "node:test";
import { APP_TRANSLATIONS_ASIAN } from "../src/appLanguageText.ts";
import {
  AUTH_EXTRA_ASIAN, AUTH_TRANSLATIONS_ASIAN, CHANNEL_TRANSLATIONS_ASIAN, GROUP_PANEL_TRANSLATIONS_ASIAN,
} from "../src/secondaryLanguageText.ts";
import { CHAT_TEXT } from "../src/chatText.ts";
import { CALL_TRANSLATIONS, CALL_KEYS } from "../src/callText.ts";
import { CONTACTS_TEXT } from "../src/contactsText.ts";
import { UPDATE_TEXT, UPDATE_CENTER_TEXT } from "../src/updateText.ts";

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

test("all four added web languages have complete main navigation and settings catalogues", () => {
  for (const language of ["zh-CN", "zh-TW", "ko", "ja"] as const) {
    assert.equal(Object.keys(APP_TRANSLATIONS_ASIAN[language] ?? {}).length, 156, language);
    assert.equal(Object.keys(AUTH_TRANSLATIONS_ASIAN[language] ?? {}).length, 26, language);
    assert.equal(Object.keys(AUTH_EXTRA_ASIAN[language] ?? {}).length, 20, language);
    assert.equal(Object.keys(CHANNEL_TRANSLATIONS_ASIAN[language] ?? {}).length, 28, language);
    assert.equal(Object.keys(GROUP_PANEL_TRANSLATIONS_ASIAN[language] ?? {}).length, 9, language);
  }
});

test("chat, call, contacts and update catalogues resolve all ten languages", () => {
  for (const language of APP_LANGUAGES) {
    assert.ok(CHAT_TEXT[language].reportGroup);
    assert.ok(CHAT_TEXT[language].locationWants.includes("{name}"));
    assert.ok(CHAT_TEXT[language].locationWants.includes("{user}"));
    assert.ok(CALL_TRANSLATIONS[language].voiceCall);
    assert.equal(Object.keys(CALL_TRANSLATIONS[language]).length, CALL_KEYS.length);
    assert.ok(CONTACTS_TEXT[language].membersSelected.includes("{n}"));
    assert.ok(UPDATE_TEXT[language].ready);
    assert.ok(UPDATE_CENTER_TEXT[language].preferencesTitle);
  }
  assert.notEqual(CHAT_TEXT["zh-CN"].reportGroup, CHAT_TEXT.en.reportGroup);
  assert.notEqual(CALL_TRANSLATIONS.ja.voiceCall, CALL_TRANSLATIONS.en.voiceCall);
  assert.notEqual(UPDATE_CENTER_TEXT.ko.preferencesTitle, UPDATE_CENTER_TEXT.en.preferencesTitle);
});
