import test from "node:test";
import assert from "node:assert/strict";
import worker, { normalizeChannelId, verifyFirebaseToken } from "./index.js";

const originalFetch = globalThis.fetch;
let signingKeys;
let privateKey;
let geminiResult;

function base64Url(bytes) {
  return Buffer.from(bytes).toString("base64url");
}

async function makeToken(projectId = "test-project") {
  const header = base64Url(JSON.stringify({ alg: "RS256", kid: "test-key", typ: "JWT" }));
  const now = Math.floor(Date.now() / 1000);
  const payload = base64Url(JSON.stringify({
    aud: projectId,
    iss: `https://securetoken.google.com/${projectId}`,
    sub: "anonymous-user",
    iat: now,
    exp: now + 3600
  }));
  const data = new TextEncoder().encode(`${header}.${payload}`);
  const signature = await crypto.subtle.sign("RSASSA-PKCS1-v1_5", privateKey, data);
  return `${header}.${payload}.${base64Url(signature)}`;
}

test.before(async () => {
  const pair = await crypto.subtle.generateKey({
    name: "RSASSA-PKCS1-v1_5",
    modulusLength: 2048,
    publicExponent: new Uint8Array([1, 0, 1]),
    hash: "SHA-256"
  }, true, ["sign", "verify"]);
  privateKey = pair.privateKey;
  const publicJwk = await crypto.subtle.exportKey("jwk", pair.publicKey);
  signingKeys = [{ ...publicJwk, kid: "test-key", use: "sig" }];
  geminiResult = {
    suspicionScore: 5,
    suspicious: false,
    harmful: false,
    reason: "",
    audience: "unknown"
  };
  globalThis.fetch = async (input) => {
    const url = String(input);
    if (url.startsWith("https://www.googleapis.com/service_accounts/")) {
      return Response.json({ keys: signingKeys }, {
        headers: { "Cache-Control": "public, max-age=3600" }
      });
    }
    if (url.startsWith("https://generativelanguage.googleapis.com/")) {
      return Response.json({
        candidates: [{ content: { parts: [{ text: JSON.stringify(geminiResult) }] } }]
      });
    }
    throw new Error(`Unexpected fetch URL: ${url}`);
  };
});

test.after(() => {
  globalThis.fetch = originalFetch;
});

test("normalizes public Telegram channel identifiers and rejects invite links", () => {
  assert.equal(normalizeChannelId("@ExampleChannel"), "@examplechannel");
  assert.equal(normalizeChannelId("https://t.me/ExampleChannel"), "@examplechannel");
  assert.equal(normalizeChannelId("+privateInvite"), null);
});

test("verifies Firebase ID token signature, audience and issuer", async () => {
  const token = await makeToken();
  assert.equal(await verifyFirebaseToken(token, "test-project"), "anonymous-user");
  await assert.rejects(verifyFirebaseToken(token, "another-project"));
});

test("blocks requests without a Firebase bearer token", async () => {
  let databaseTouched = false;
  const response = await worker.fetch(new Request("https://example.workers.dev", {
    method: "POST",
    body: JSON.stringify({ operation: "search", query: "safe words" })
  }), {
    FIREBASE_PROJECT_ID: "test-project",
    DB: { prepare() { databaseTouched = true; throw new Error("unexpected database access"); } }
  });
  assert.equal(response.status, 401);
  assert.equal(databaseTouched, false);
});

test("moderates an authenticated search and denies invalid operations", async () => {
  const token = await makeToken();
  const env = {
    FIREBASE_PROJECT_ID: "test-project",
    GEMINI_API_URL: "https://generativelanguage.googleapis.com/v1beta/models/model:generateContent",
    GEMINI_API_KEY: "test-key",
    RATE_LIMIT_HMAC_KEY: "test-rate-limit-key",
    DB: {
      prepare(sql) {
        assert.match(sql, /request_limits/);
        return { bind() { return { async first() { return { request_count: 1 }; } }; } };
      }
    }
  };
  const response = await worker.fetch(new Request("https://example.workers.dev", {
    method: "POST",
    headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
    body: JSON.stringify({ operation: "search", query: "safe words" })
  }), env);
  assert.equal(response.status, 200);
  assert.equal((await response.json()).allowed, true);

  const invalidOperation = await worker.fetch(new Request("https://example.workers.dev", {
    method: "POST",
    headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
    body: JSON.stringify({ operation: "unknown" })
  }), env);
  assert.equal(invalidOperation.status, 404);
});

test("enforces the per-IP request limit before calling Gemini", async () => {
  const token = await makeToken();
  let geminiCalled = false;
  const response = await worker.fetch(new Request("https://example.workers.dev", {
    method: "POST",
    headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
    body: JSON.stringify({ operation: "search", query: "safe words" })
  }), {
    FIREBASE_PROJECT_ID: "test-project",
    RATE_LIMIT_HMAC_KEY: "test-rate-limit-key",
    DB: {
      prepare(sql) {
        assert.match(sql, /request_limits/);
        return { bind() { return { async first() { return { request_count: 41 }; } }; } };
      }
    },
    get GEMINI_API_URL() {
      return "https://generativelanguage.googleapis.com/v1beta/models/model:generateContent";
    },
    get GEMINI_API_KEY() {
      geminiCalled = true;
      return "test-key";
    }
  });
  assert.equal(response.status, 429);
  assert.equal(geminiCalled, false);
});

test("stores suspicious channels as pending and keeps them blocked", async () => {
  const token = await makeToken();
  geminiResult = {
    suspicionScore: 41,
    suspicious: false,
    harmful: false,
    reason: "needs human review",
    audience: "both"
  };
  let inserted;
  const env = {
    FIREBASE_PROJECT_ID: "test-project",
    GEMINI_API_URL: "https://generativelanguage.googleapis.com/v1beta/models/model:generateContent",
    GEMINI_API_KEY: "test-key",
    RATE_LIMIT_HMAC_KEY: "test-rate-limit-key",
    DB: {
      prepare(sql) {
        return {
          bind(...args) {
            return {
              async first() {
                if (sql.includes("request_limits")) return { request_count: 1 };
                return null;
              },
              async run() {
                if (sql.includes("INSERT INTO telegram_channels")) inserted = args;
                return {};
              }
            };
          }
        };
      }
    }
  };
  const response = await worker.fetch(new Request("https://example.workers.dev", {
    method: "POST",
    headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
    body: JSON.stringify({
      operation: "channel",
      channelId: "@examplechannel",
      name: "Example",
      avatarUrl: "",
      identity: "women"
    })
  }), env);
  const result = await response.json();
  assert.equal(response.status, 200);
  assert.equal(result.allowed, false);
  assert.equal(result.status, "pending");
  assert.ok(inserted);
  assert.equal(inserted[0].length, 64);
  assert.equal(inserted[3], 41);
});

test("scheduled cleanup expires request-limit identifiers", async () => {
  let cutoff;
  await worker.scheduled({}, {
    DB: {
      prepare(sql) {
        assert.match(sql, /DELETE FROM request_limits/);
        return { bind(value) { cutoff = value; return { async run() { return {}; } }; } };
      }
    }
  });
  assert.ok(cutoff <= Math.floor(Date.now() / 1000) - 86400);
});
