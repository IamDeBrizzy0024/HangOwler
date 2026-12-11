import test from "node:test";
import assert from "node:assert/strict";
import worker from "../worker/index.ts";
import { signToken } from "../worker/auth.ts";

const SECRET = "saved-messages-test-secret";
const USER = {
  id: "11111111-1111-4111-8111-111111111111",
  username: "owl@example.com",
  public_username: "owl_one",
  display_name: "Owl",
  password_hash: "hash",
  password_salt: "salt",
  bio: "",
  created_at: "2026-01-01T00:00:00.000Z"
};

test("Saved Messages creates one private account-owned space and reuses it", async () => {
  let savedConversationId: string | null = null;
  const writes: Array<{ sql: string; args: unknown[] }> = [];
  const db = {
    prepare(sql: string) {
      let args: unknown[] = [];
      return {
        bind(...values: unknown[]) { args = values; return this; },
        async first() {
          if (/FROM users WHERE id = \?/.test(sql)) return USER;
          if (/SELECT conversation_id FROM saved_message_spaces WHERE user_id=\?/.test(sql)) {
            return savedConversationId ? { conversation_id: savedConversationId } : null;
          }
          return null;
        },
        async all() { return { results: [], success: true }; },
        async run() {
          writes.push({ sql, args });
          if (/INSERT OR IGNORE INTO saved_message_spaces/.test(sql)) {
            savedConversationId ??= String(args[1]);
          }
          return { success: true, meta: { changes: 1 } };
        }
      };
    },
    async batch(statements: Array<{ run: () => Promise<unknown> }>) {
      return Promise.all(statements.map((statement) => statement.run()));
    }
  };
  const env = {
    DB: db,
    JWT_SECRET: SECRET,
    VAPID_PRIVATE_KEY: "",
    ASSETS: { fetch: async () => new Response("<html></html>") },
    CHAT_ROOMS: { idFromName: (name: string) => name, get: () => ({ fetch: async () => new Response("{}") }) }
  } as never;
  const token = await signToken({ id: USER.id, username: USER.username }, SECRET);
  const request = () => worker.fetch(new Request("https://hangowler.test/api/saved-messages", {
    headers: { cookie: `__Host-hangowler_session=${token}` }
  }), env);

  const first = await request();
  assert.equal(first.status, 201);
  const firstBody = await first.json() as { conversation: { id: string; title: string; isGroup: boolean } };
  assert.match(firstBody.conversation.id, /^[a-f0-9-]{36}$/i);
  assert.equal(firstBody.conversation.title, "Saved Messages");
  assert.equal(firstBody.conversation.isGroup, false);
  assert.equal(writes.length, 3);

  const second = await request();
  assert.equal(second.status, 200);
  const secondBody = await second.json() as { conversation: { id: string } };
  assert.equal(secondBody.conversation.id, firstBody.conversation.id);
  assert.equal(writes.length, 3);
});
