const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const test = require("node:test");
const vm = require("node:vm");

const guardScript = fs.readFileSync(
  path.join(__dirname, "../../main/assets/telegram_guard.js"), "utf8"
);

async function visibilityMessages(
  authenticationSelector,
  bodyText = "",
  pathname = "/a/",
  hash = "",
  homeSelector = "",
  conversationSelector = "",
  globalTitleSelector = "",
  observedChannelRequests = []
) {
  const messages = [];
  let onNativeMessage;
  const globalTitle = {
    innerText: "Account",
    textContent: "Account",
    closest() {
      return { querySelector() { return null; } };
    },
    parentElement: { querySelector() { return null; } }
  };
  const nativeBridge = {
    addEventListener(_type, listener) {
      onNativeMessage = listener;
    },
    postMessage(value) {
      const message = JSON.parse(value);
      messages.push(message);
      if (message.type === "channel") {
        observedChannelRequests.push(message);
        setTimeout(() => onNativeMessage({
          data: JSON.stringify({ id: message.id, result: { allowed: true } })
        }), 0);
      }
    }
  };
  const document = {
    body: { innerText: bodyText },
    documentElement: { style: { setProperty() {} } },
    querySelector(selector) {
      return authenticationSelector && selector.includes(authenticationSelector)
        || homeSelector && selector.includes(homeSelector)
        || conversationSelector && selector.includes(conversationSelector) ? {}
        : globalTitleSelector === selector ? globalTitle : null;
    },
    querySelectorAll() {
      return [];
    },
    addEventListener() {}
  };
  class MutationObserver {
    observe() {}
  }
  class KeyboardEvent {}
  const context = {
    window: { MuslimTelegramGateNative: nativeBridge, addEventListener() {} },
    document,
    location: {
      pathname,
      search: "",
      hash,
      hostname: "web.telegram.org",
      href: "https://web.telegram.org/a/"
    },
    history: { pushState() {}, replaceState() {} },
    MutationObserver,
    URL,
    URLSearchParams,
    setTimeout,
    clearTimeout,
    getComputedStyle: () => ({ backgroundImage: "" }),
    Event,
    KeyboardEvent
  };
  vm.runInNewContext(guardScript, context);
  await new Promise((resolve) => setTimeout(resolve, 240));
  return messages.filter((message) => message.type === "visibility")
    .map((message) => message.visible);
}

test("shows Telegram's phone authentication screen", async () => {
  assert.deepEqual(await visibilityMessages("input[type='tel']"), [true, false]);
});

test("shows Telegram's QR authentication screen", async () => {
  assert.deepEqual(await visibilityMessages(".qr-container"), [true, false]);
});

test("shows Telegram Web auth pages using login and phone selectors", async () => {
  assert.deepEqual(await visibilityMessages(".login-form"), [true, false]);
  assert.deepEqual(await visibilityMessages(null, "تسجيل الدخول برقم الهاتف"), [true, false]);
});

test("keeps an unrecognized Telegram screen blocked", async () => {
  assert.deepEqual(await visibilityMessages(null, "", "/z/"), [true, true]);
});

test("keeps Telegram root, K, or A routes blocked until auth DOM is confirmed", async () => {
  assert.deepEqual(await visibilityMessages(null, "", "/"), [true, true]);
  assert.deepEqual(await visibilityMessages(null, "", "/k/"), [true, true]);
  assert.deepEqual(await visibilityMessages(null, "", "/a/"), [true, true]);
  assert.deepEqual(await visibilityMessages(null, "", "/a/", "#/login"), [true, true]);
});

test("shows a verified authenticated chat list on the K route without an active conversation", async () => {
  assert.deepEqual(await visibilityMessages(null, "", "/k/", "", ".chat-list"), [true, false]);
  assert.deepEqual(await visibilityMessages(null, "", "/k/", "", "[data-testid='chat-list']"), [true, false]);
});

test("keeps a chat list blocked while an active conversation awaits channel review", async () => {
  assert.deepEqual(await visibilityMessages(
    null, "", "/k/", "", ".chat-list", ".messages-container"
  ), [true, true]);
});

test("keeps a chat list blocked while a peer route is still loading", async () => {
  assert.deepEqual(await visibilityMessages(null, "", "/k/", "#@channel", ".chat-list"), [true, true]);
});

test("does not treat a global top-bar account title as an active channel", async () => {
  const channelRequests = [];
  assert.deepEqual(await visibilityMessages(
    null, "", "/k/", "", ".chat-list", "", ".topbar .user-title", channelRequests
  ), [true, false]);
  assert.equal(channelRequests.length, 0);
});

test("reviews a top-bar peer title when an active conversation is present", async () => {
  const channelRequests = [];
  assert.deepEqual(await visibilityMessages(
    null, "", "/k/", "", "", ".messages-container", ".topbar .user-title", channelRequests
  ), [true, true, false]);
  assert.equal(channelRequests.length, 1);
});

test("keeps unidentified peer fragments blocked", async () => {
  assert.deepEqual(await visibilityMessages(null, "", "/", "#@somechannel"), [true, true]);
  assert.deepEqual(await visibilityMessages(null, "", "/a/", "#@somechannel"), [true, true]);
});

test("shows auth wrappers and QR login variants", async () => {
  assert.deepEqual(await visibilityMessages(".auth-wrapper"), [true, false]);
  assert.deepEqual(await visibilityMessages(".login-wrapper"), [true, false]);
});
