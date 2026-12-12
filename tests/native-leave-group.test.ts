import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";

const dir = "../native-android/app/src/main/java/com/hangowler/nativebeta/";
const api = readFileSync(new URL(dir + "HangOwlerApi.kt", import.meta.url), "utf8");
const app = readFileSync(new URL(dir + "MainActivity.kt", import.meta.url), "utf8");
const worker = readFileSync(new URL("../worker/index.ts", import.meta.url), "utf8");

test("leave group client calls the Worker route that removes only the caller's membership", () => {
  assert.match(api, /suspend fun leaveConversation\(conversationId: String\): ApiResult =\s*request\("\/api\/conversations\/\$conversationId", "DELETE"\)/);
  assert.match(worker, /leaveMatch && request\.method === "DELETE"/);
  assert.match(worker, /DELETE FROM conversation_members WHERE conversation_id = \? AND user_id = \?/);
});

test("leave group is a confirmed action offered only in the group menu", () => {
  assert.match(app, /api\.leaveConversation\(conversationId\)/);
  assert.match(app, /showLeaveGroup = true/);
  const menuStart = app.indexOf('appText("Report group", activeAppLanguage), color = MaterialTheme.colorScheme.error');
  const leaveItem = app.indexOf('appText("Leave group", activeAppLanguage), color = MaterialTheme.colorScheme.error) },');
  assert.ok(menuStart > 0 && leaveItem > menuStart, "Leave group must sit in the group-only menu next to Report group");
  assert.ok(app.indexOf("onBack()", app.indexOf("api.leaveConversation")) > 0, "Leaving must return to the list");
});
