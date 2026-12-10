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
  assert.doesNotMatch(main, /More settings are on the way/.test("") ? /$^/ : /Text\(appText\(appText\("More settings are on the way/);
});
