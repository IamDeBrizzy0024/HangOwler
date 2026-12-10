import test from "node:test";
import assert from "node:assert/strict";
import { readUpdatePreferences, shouldShowUpdateReminders, UPDATE_PREFERENCES_KEY } from "../src/updatePreferences.ts";

test("update preferences default to safe, usable values when storage is unavailable", () => {
  const original = Object.getOwnPropertyDescriptor(globalThis, "localStorage");
  try {
    Object.defineProperty(globalThis, "localStorage", { configurable: true, value: { getItem: () => null } });
    assert.deepEqual(readUpdatePreferences(), { autoCheck: true, network: "wifi", reminder: true });
    assert.equal(shouldShowUpdateReminders(), true);
  } finally {
    if (original) Object.defineProperty(globalThis, "localStorage", original);
    else Reflect.deleteProperty(globalThis, "localStorage");
  }
});

test("a disabled reminder preference suppresses automatic update prompts", () => {
  const original = Object.getOwnPropertyDescriptor(globalThis, "localStorage");
  try {
    Object.defineProperty(globalThis, "localStorage", {
      configurable: true,
      value: { getItem: (key: string) => key === UPDATE_PREFERENCES_KEY ? JSON.stringify({ reminder: false, network: "any" }) : null },
    });
    assert.equal(shouldShowUpdateReminders(), false);
    assert.deepEqual(readUpdatePreferences(), { autoCheck: true, network: "any", reminder: false });
  } finally {
    if (original) Object.defineProperty(globalThis, "localStorage", original);
    else Reflect.deleteProperty(globalThis, "localStorage");
  }
});
