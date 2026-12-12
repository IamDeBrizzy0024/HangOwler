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
    if (char === '"' || char === "'" || char === String.fromCharCode(96)) quote = char;
    else if (char === "(") depth += 1;
    else if (char === ")" && --depth === 0) return i;
  }
  return -1;
}

function kotlinMapKeys(marker: string): Set<string> {
  const markerIndex = nativeSource.indexOf(marker);
  assert.notEqual(markerIndex, -1, "Missing native translation map: " + marker);
  const open = nativeSource.indexOf("(", markerIndex);
  const close = matchingParen(nativeSource, open);
  assert.notEqual(close, -1, "Unclosed native translation map: " + marker);
  const block = nativeSource.slice(open + 1, close);
  return new Set([...block.matchAll(/"((?:\\\\.|[^"\\\\])*)"\\s+to\\s+(?:listOf|")/g)]
    .map(match => match[1].replace(/\\\\\"/g, '"').replace(/\\\\\\\\/g, "\\\\")));
}

function nativeCatalogKeys(kind: "common" | "t"): Set<string> {
  const names = [...nativeSource.matchAll(new RegExp(
    `private fun appText${kind === "common" ? "Common" : "T"}Part\\\\d+\\\\(\\\\): Map<String, List<String>> = mapOf\\\\(`,
    "g",
  ))].map(match => match[0]);
  assert.ok(names.length > 0, "Missing split native translation catalog: " + kind);
  const keys = new Set<string>();
  for (const marker of names) for (const key of kotlinMapKeys(marker)) keys.add(key);
  return keys;
}

function assertTenLanguageLists(kind: "common" | "t"): void {
  const pattern = new RegExp(
    `private fun appText${kind === "common" ? "Common" : "T"}Part\\\\d+\\\\(\\\\): Map<String, List<String>> = mapOf\\\\(`,
    "g",
  );
  const markers = [...nativeSource.matchAll(pattern)].map(match => match[0]);
  assert.ok(markers.length > 0, "Missing split native translation catalog: " + kind);
  for (const marker of markers) {
    const markerIndex = nativeSource.indexOf(marker);
    const open = nativeSource.indexOf("(", markerIndex);
    const close = matchingParen(nativeSource, open);
    assert.notEqual(close, -1, "Unclosed native translation map: " + marker);
    const block = nativeSource.slice(open + 1, close);
    const entries = [...block.matchAll(/"((?:\\\\.|[^"\\\\])*)"\\s+to\\s+listOf\\s*\\(/g)];
    for (const entry of entries) {
      const listOpen = open + 1 + entry.index! + entry[0].lastIndexOf("(");
      const listClose = matchingParen(nativeSource, listOpen);
      assert.notEqual(listClose, -1, "Unclosed translation list: " + entry[1]);
      const values = [...nativeSource.slice(listOpen + 1, listClose).matchAll(/"(?:\\\\.|[^"\\\\])*"/g)];
      assert.equal(values.length, 10, entry[1] + " must translate all ten languages");
    }
  }
}

test("every literal native appText key is covered by all ten native language catalogues", () => {
  const common = kotlinMapKeys("val common = mapOf(");
  const base = kotlinMapKeys("val t = mapOf(");
  for (const key of ["Incoming call", "Audio call", "Video call", "Call ringtone", "For message notifications only"]) {
    assert.ok(common.has(key) || base.has(key), "Missing localized notification label: " + key);
  }
  const used = new Set([...nativeSource.matchAll(/appText\(\s*"((?:\\.|[^"\\])*)"/g)]
    .map(match => match[1].replace(/\\"/g, '"').replace(/\\\\/g, "\\"))
    .filter(key => !["@","⌄","✓"].includes(key)));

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
    const marker = "AppLanguage." + enumName + " -> mapOf(";
    const languageMap = nativeSource.includes(marker) ? kotlinMapKeys(marker) : new Set<string>();
    const available = new Set([...common, ...base, ...languageMap]);
    const missing = [...used].filter(key => !available.has(key));
    assert.deepEqual(missing, [], language + " has untranslated native appText keys");
  }
});

test("every native translation array supplies all ten supported languages", () => {
  assertTenLanguageLists("val common = mapOf(");
  assertTenLanguageLists("val t = mapOf(");
});

test("literal native Text labels are routed through the translation catalogue", () => {
  const available = new Set([
    ...kotlinMapKeys("val common = mapOf("),
    ...kotlinMapKeys("val t = mapOf("),
  ]);
  for (const enumName of ["English", "Kiswahili", "French", "Arabic", "Portuguese", "Spanish", "ChineseSimplified", "ChineseTraditionalTaiwan", "Korean", "Japanese"]) {
    const marker = "AppLanguage." + enumName + " -> mapOf(";
    if (nativeSource.includes(marker)) for (const key of kotlinMapKeys(marker)) available.add(key);
  }
  const direct = [...nativeSource.matchAll(/(?<!app)Text\(\s*"((?:\\.|[^"\\])*)"/g)]
    .map(match => match[1].replace(/\\"/g, '"').replace(/\\\\/g, "\\"));
  const untranslated = direct.filter(key => !key.includes("$") && key !== "★" && key !== "G" && !available.has(key));
  assert.deepEqual(untranslated, []);
});
