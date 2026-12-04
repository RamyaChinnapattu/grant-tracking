import test from "node:test";
import assert from "node:assert/strict";
import {
  clearAuthSession,
  getAuthenticatedSession,
  getDashboardHomePath,
  parseJwtPayload,
} from "./authSession.js";

function makeJwt(payload) {
  const header = Buffer.from(JSON.stringify({ alg: "HS256", typ: "JWT" })).toString("base64url");
  const body = Buffer.from(JSON.stringify(payload)).toString("base64url");
  return `${header}.${body}.signature`;
}

function createMemoryStorage(initial = {}) {
  const store = new Map(Object.entries(initial).map(([k, v]) => [k, String(v)]));
  return {
    getItem: (key) => (store.has(key) ? store.get(key) : null),
    setItem: (key, value) => store.set(key, String(value)),
    removeItem: (key) => store.delete(key),
  };
}

test("getDashboardHomePath maps all five roles to their dedicated dashboards", () => {
  assert.equal(getDashboardHomePath("ADMIN"), "/admin-dashboard");
  assert.equal(getDashboardHomePath("BENEFICIARY"), "/beneficiary-dashboard");
  assert.equal(getDashboardHomePath("OFFICER", "FIELD"), "/field-officer-dashboard");
  assert.equal(getDashboardHomePath("OFFICER", "DISTRICT"), "/district-officer-dashboard");
  assert.equal(getDashboardHomePath("OFFICER", "FINANCE"), "/finance-officer-dashboard");
});

test("getAuthenticatedSession reads authenticated role from JWT and rejects tampered localStorage role", () => {
  const futureExp = Math.floor(Date.now() / 1000) + 3600;
  const fieldToken = makeJwt({ sub: "field@test.local", role: "OFFICER", officerLevel: "FIELD", exp: futureExp });

  const validStorage = createMemoryStorage({
    token: fieldToken,
    role: "OFFICER",
    officerLevel: "FIELD",
  });
  const session = getAuthenticatedSession(validStorage);
  assert.deepEqual(session, {
    token: fieldToken,
    role: "OFFICER",
    officerLevel: "FIELD",
  });

  const tamperedRoleStorage = createMemoryStorage({
    token: fieldToken,
    role: "ADMIN",
    officerLevel: "FIELD",
  });
  assert.equal(getAuthenticatedSession(tamperedRoleStorage), null);
  assert.equal(tamperedRoleStorage.getItem("token"), null);

  const tamperedLevelStorage = createMemoryStorage({
    token: fieldToken,
    role: "OFFICER",
    officerLevel: "FINANCE",
  });
  assert.equal(getAuthenticatedSession(tamperedLevelStorage), null);
  assert.equal(tamperedLevelStorage.getItem("token"), null);
});

test("parseJwtPayload rejects expired tokens and clearAuthSession removes auth keys", () => {
  const expiredToken = makeJwt({
    sub: "user@test.local",
    role: "BENEFICIARY",
    exp: Math.floor(Date.now() / 1000) - 60,
  });
  assert.equal(parseJwtPayload(expiredToken), null);

  const storage = createMemoryStorage({ token: "abc", role: "ADMIN", fullName: "Admin" });
  clearAuthSession(storage);
  assert.equal(storage.getItem("token"), null);
  assert.equal(storage.getItem("role"), null);
  assert.equal(storage.getItem("fullName"), null);
});
