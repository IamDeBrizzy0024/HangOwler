import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";

const nativeSource = readFileSync(
  new URL("../native-android/app/src/main/java/com/hangowler/nativebeta/MainActivity.kt", import.meta.url),
  "utf8",
);

function matchingParen(source: string, open: number): number {
  let depth = 0;
  let quote = "";
  let escaped = false;
  for (let i = open; i < source.length; i += 1) {
    const char = source[i];
    if (quote) {
      if (escaped) escaped = false;
      else if (char === "\\") escaped = true;
      else if (char === quote) quote = "";
      continue;
    }
    if (char === '"' || char === "'" || char === "`") quote = char;
    else if (char === "(") depth += 1;
    else if (char === ")" && --depth === 0) return i;
  }
  return -1;
}

function kotlinMapKeys(marker: string): Set<string> {
  const markerIndex = nativeSource.indexOf(marker);
  assert.notEqual(markerIndex, -1, `Missing native translation map: ${marker}`);
  const open = nativeSource.indexOf("(", markerIndex);
  const close = matchingParen(nativeSource, open);
  assert.notEqual(close, -1, `Unclosed native translation map: ${marker}`);
  const block = nativeSource.slice(open + 1, close);
  return new Set([...block.matchAll(/"((?:\\.|[^"\\])*)"\s+to\s+(?:listOf|")/g)]
    .map(match => match[1].replace(/\\"/g, '"').replace(/\\\\/g, "\\")));
}

test("every literal native appText key is covered by all ten native language catalogues", () => {
  const common = kotlinMapKeys("val common = mapOf(");
  const base = kotlinMapKeys("val t = mapOf(");
  const additional = kotlinMapKeys("val additional = mapOf(");
  const used = new Set([...nativeSource.matchAll(/appText\(\s*"((?:\\.|[^"\\])*)"/g)]
    .map(match => match[1].replace(/\\"/g, '"').replace(/\\\\/g, "\\")));

  for (const [language, enumName] of [
    ["en", "English"],
    ["sw", "Kiswahili"],
    ["fr", "French"],
    ["ar", "Arabic"],
    ["pt", "Portuguese"],
    ["es", "Spanish"],
    ["zh-CN", "ChineseSimplified"],
    ["zh-TW", "ChineseTraditionalTaiwan"],
    ["ko", "Korean"],
    ["ja", "Japanese"],
  ] as const) {
    const marker = `AppLanguage.${enumName} -> mapOf(`;
    const languageMap = nativeSource.includes(marker) ? kotlinMapKeys(marker) : new Set<string>();
    const available = new Set([...common, ...base, ...additional, ...languageMap]);
    const missing = [...used].filter(key => !available.has(key));
    assert.deepEqual(missing, [], `${language} has untranslated native appText keys`);
  }
});

test("literal native Text labels are routed through the translation catalogue", () => {
  const available = new Set([
    ...kotlinMapKeys("val common = mapOf("),
    ...kotlinMapKeys("val t = mapOf("),
    ...kotlinMapKeys("val additional = mapOf("),
  ]);
  for (const enumName of ["English", "Kiswahili", "French", "Arabic", "Portuguese", "Spanish", "ChineseSimplified", "ChineseTraditionalTaiwan", "Korean", "Japanese"]) {
    const marker = `AppLanguage.${enumName} -> mapOf(`;
    if (nativeSource.includes(marker)) for (const key of kotlinMapKeys(marker)) available.add(key);
  }
  const direct = [...nativeSource.matchAll(/(?<!app)Text\(\s*"((?:\\.|[^"\\])*)"/g)]
    .map(match => match[1].replace(/\\"/g, '"').replace(/\\\\/g, "\\"));
  const untranslated = direct.filter(key => !key.includes("$") && key !== "★" && !available.has(key));
  assert.deepEqual(untranslated, []);
});
