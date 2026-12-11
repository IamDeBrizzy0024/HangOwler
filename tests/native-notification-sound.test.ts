import assert from "node:assert/strict";
import { existsSync, readFileSync, statSync } from "node:fs";
import test from "node:test";

const base = "native-android/app/src/main/";
const read = (path: string) => readFileSync(base + path, "utf8");
const kt = "java/com/hangowler/nativebeta/";

test("owl-hoot notification and ring sounds ship as raw resources", () => {
  for (const file of ["owl_hoot.wav", "owl_hoot_ring.wav"]) {
    assert.ok(existsSync(base + "res/raw/" + file), `${file} is missing`);
    assert.ok(statSync(base + "res/raw/" + file).size > 10_000, `${file} looks empty`);
  }
});

test("FCM service and call ringing honour the saved notification preferences", () => {
  const service = read(kt + "HangOwlerMessagingService.kt");
  assert.match(service, /HangOwlerNotifications\.messageChannelId/);
  assert.match(service, /prefs\.getBoolean\(if \(isGroup\) "groups" else "messages", true\)/);
  assert.match(service, /prefs\.getBoolean\("previews", true\)/);
  const calls = read(kt + "NativeCallEngine.kt");
  assert.match(calls, /getBoolean\("calls", true\)/);
  assert.match(calls, /owlRingUri/);
  assert.match(calls, /vibrationEnabled/);
});

test("Settings exposes a real alert-sound selector and no unfinished-feature placeholders", () => {
  const main = read(kt + "MainActivity.kt");
  assert.match(main, /"sound_choice"/);
  assert.doesNotMatch(main, /Text\(appText\(appText\("Owl-hoot sound selection and live push-notification routing/);
  assert.doesNotMatch(main, /Text\(appText\(appText\("More settings are on the way/);
});

test("contact discovery is consent-first and never ships without the READ_CONTACTS prompt", () => {
  const main = read(kt + "MainActivity.kt");
  const manifest = read("AndroidManifest.xml");
  assert.match(manifest, /android\.permission\.READ_CONTACTS/);
  assert.match(main, /ActivityResultContracts\.RequestPermission/);
  assert.match(main, /checkSelfPermission\(\s*contactsContext, android\.Manifest\.permission\.READ_CONTACTS/);
  assert.match(main, /api\.matchContacts\(chunk\)/);
});

test("no user-facing Text() literal bypasses appText at runtime", () => {
  const main = read(kt + "MainActivity.kt");
  const bare = [...main.matchAll(/(?<!app)Text\(\s*"((?:\\.|[^"\\])*)"/g)]
    .map(match => match[1])
    .filter(text => !text.includes("$") && text !== "@" && text !== "★");
  assert.deepEqual(bare, [], "these labels are in the catalogue but never translated when shown");
});

test("update, call and attachment status messages are translated where they are displayed", () => {
  const main = read(kt + "MainActivity.kt");
  assert.match(main, /Text\(appText\(updateState, activeAppLanguage\)/);
  assert.match(main, /Text\(\s*appText\(sendError!!, activeAppLanguage\)/);
  assert.match(main, /appText\(it, activeAppLanguage\)/);
});

test("in-chat owl sounds ship, play on send and receive, and the open chat suppresses a duplicate notification", () => {
  for (const file of ["owl_chat_in.wav", "owl_chat_out.wav"]) {
    assert.ok(existsSync(base + "res/raw/" + file), `${file} is missing`);
    assert.ok(statSync(base + "res/raw/" + file).size > 5_000, `${file} looks empty`);
  }
  const main = read(kt + "MainActivity.kt");
  assert.match(main, /playInChat\(context, incoming = true\)/);
  assert.match(main, /playInChat\(context, incoming = false\)/);
  const service = read(kt + "HangOwlerMessagingService.kt");
  assert.match(service, /openConversationId/);
});

test("message and call channels use a fresh generation so the owl sound actually attaches", () => {
  const notifications = read(kt + "HangOwlerNotifications.kt");
  assert.match(notifications, /CHANNEL_GENERATION = "v2"/);
  assert.match(notifications, /retireOldChannels/);
});

test("Settings has Sounds and Device sections and keeps Update Center last", () => {
  const main = read(kt + "MainActivity.kt");
  const settings = main.slice(main.indexOf("private fun SettingsPanel("), main.indexOf("private fun ConversationList("));
  const order = ["\"Notifications\"", "\"Sounds\"", "\"Device\"", "\"Appearance\"", "\"Language\"", "\"Privacy\"", "\"Account\"", "\"Update Center\""]
    .map(label => settings.indexOf(`Text(appText(${label.startsWith('"Notif') || label.startsWith('"Appear') || label.startsWith('"Lang') || label.startsWith('"Priv') || label.startsWith('"Acc') || label.startsWith('"Upd') ? "appText(" : ""}${label}`));
  assert.ok(order.every(index => index > 0), "a settings section is missing");
  assert.deepEqual([...order].sort((a, b) => a - b), order, "settings sections are out of order");
});

test("bottom navigation is a standard full-width bar, not a floating pill", () => {
  const main = read(kt + "MainActivity.kt");
  assert.doesNotMatch(main, /Floating pill navigation/);
  assert.match(main, /Standard full-width Material 3 navigation bar/);
});
