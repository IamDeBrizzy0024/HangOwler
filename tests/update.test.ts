import assert from "node:assert/strict";
import test from "node:test";
import { UPDATE_TEXT } from "../src/updateText.ts";

test("every in-app update string exists, is non-empty and is translated in all six languages", () => {
  const languages = Object.keys(UPDATE_TEXT);
  assert.deepEqual(languages.sort(), ["ar", "en", "es", "fr", "pt", "sw"]);
  const keys = Object.keys(UPDATE_TEXT.en);
  for (const language of languages) {
    assert.deepEqual(Object.keys((UPDATE_TEXT as Record<string, Record<string, string>>)[language]).sort(), [...keys].sort(), `${language} keys`);
    for (const key of keys) {
      const value = (UPDATE_TEXT as Record<string, Record<string, string>>)[language][key];
      assert.ok(value.trim().length > 0, `${language}.${key} empty`);
      if (language !== "en" && key !== "version") assert.notEqual(value, (UPDATE_TEXT.en as Record<string, string>)[key], `${language}.${key} is still English`);
    }
  }
});
