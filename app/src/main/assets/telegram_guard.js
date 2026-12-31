(function () {
  "use strict";
  if (window.muslimTelegramGate && window.muslimTelegramGate.installed) return;

  const pending = new Map();
  const searchChecks = new Map();
  const inputTimers = new WeakMap();
  const replayedInputs = new WeakMap();
  const blockedText = "جارٍ فحص البحث أو القناة. سيبقى المحتوى محجوبًا عند تعذر الفحص.";
  let visiblePeer = "";
  let checkingPeer = "";
  let blockedPeer = "";
  let scanGeneration = 0;
  let approvedSearch = "";
  let scanTimer = 0;
  let serial = 0;
  let lastDiagnosticAt = 0;
  const nativeBridge = window.MuslimTelegramGateNative;
  if (nativeBridge && typeof nativeBridge.addEventListener === "function") {
    nativeBridge.addEventListener("message", event => {
      try {
        const reply = JSON.parse(event.data);
        onDecision(reply.id, reply.result);
      } catch (_) {
        setHidden(true, blockedText);
      }
    });
  }

  function sendNative(type, data) {
    if (!nativeBridge || typeof nativeBridge.postMessage !== "function") return false;
    nativeBridge.postMessage(JSON.stringify(Object.assign({ type }, data || {})));
    return true;
  }

  function setHidden(hidden, message) {
    if (document.documentElement) {
      document.documentElement.style.setProperty("visibility", hidden ? "hidden" : "visible", "important");
    }
    sendNative("visibility", { visible: hidden, message: message || "" });
  }

  function sendDiagnostic(state) {
    const now = Date.now ? Date.now() : 0;
    if (now && now - lastDiagnosticAt < 60000) return;
    lastDiagnosticAt = now;
    const path = String(location.pathname || "").toLowerCase();
    const route = path === "/" ? "/" : /^\/a\/?$/.test(path) ? "/a"
      : /^\/k\/?$/.test(path) ? "/k" : "/other";
    sendNative("diagnostic", {
      state,
      route,
      hashPresent: !!location.hash,
      title: document.title || "",
      readyState: document.readyState || "",
      bodyLength: document.body ? (document.body.innerText || "").length : 0,
      htmlLength: document.documentElement
        ? ((document.documentElement.innerHTML || "").length) : 0
    });
  }

  function channelSelectors() {
    return [
      ".chat-info .peer-title", ".chat-info-wrapper .peer-title",
      ".chat-info-container .peer-title", ".chat-info .title",
      ".profile-content .peer-title", "#column-center .chat-info .peer-title",
      "[data-testid='chat-info'] .peer-title", ".ChatInfo .peer-title",
      ".sidebar-header.topbar .chat-info-container .user-title",
      ".chat-info-container .user-title", ".topbar .user-title"
    ];
  }

  function hasActiveConversation() {
    return !!document.querySelector(
      ".messages-container,.messages-list,.bubbles,.bubbles-inner,.MessageList"
    );
  }

  function isAuthenticationScreen() {
    if (document.querySelector(
      ".auth-pages,.auth-page,.authPages,.authPage,.page-auth,.auth-form,"
        + ".auth-container,.auth-phone,.phone-input,.login-form,.login-page,"
        + ".qr-container,.qr-code,.qr-canvas,.qr-login,[data-testid='auth-page'],"
        + "[class*='auth' i],[class*='login' i],[class*='qr-login' i],"
          + ".auth-wrapper,.auth-form-wrapper,.login-wrapper,.phone-wrapper,"
          + "[data-testid*='login' i],[data-testid*='auth' i],"
        + "input[type='tel'],input[autocomplete='tel'],input[name='phone_number'],"
        + "form[action*='auth'],form[action*='login']"
    )) {
      return true;
    }
    const text = String(document.body && document.body.innerText || "").trim();
    if (!text) return false;
    if (/(?:log ?in|sign ?in|phone number|enter (?:your )?(?:phone|mobile)|scan qr|رمز الدخول|رقم الهاتف|ادخل رقم|أدخل رقم|تسجيل الدخول|مسح رمز|البقاء مسجل|continue with phone|log in by qr)/i
      .test(text)) {
      return true;
    }
    return !!(document.querySelector("canvas") && /(?:qrcode|qr-code|qr_code)/i
      .test(document.querySelector("canvas").className || ""));
  }

  function getPeer() {
    if (!hasActiveConversation()) return null;
    const title = channelSelectors().map(selector => document.querySelector(selector))
      .find(node => node && (node.innerText || node.textContent).trim());
    if (!title) return null;
    const name = (title.innerText || title.textContent || "").trim();
    if (!name) return null;
    const header = title.closest("header, .chat-info, .chat-info-wrapper, .chat-info-container")
      || title.parentElement;
    const image = header && header.querySelector("img[src],.person-avatar img,.avatar img");
    let avatarUrl = image && (image.currentSrc || image.src || image.getAttribute("src")) || "";
    if (!avatarUrl && header) {
      const avatar = header.querySelector(".person-avatar,.avatar");
      const background = avatar && (avatar.style.backgroundImage
        || getComputedStyle(avatar).backgroundImage);
      const match = background && background.match(/^url\(["']?(.*?)["']?\)$/);
      if (match) avatarUrl = match[1];
    }
    const root = document.querySelector("#column-center,.chat,.Chat");
    const route = location.hash || location.pathname;
    const peer = header && header.querySelector("[data-peer-id]") || root;
    const peerId = peer && (peer.getAttribute("data-peer-id") || peer.getAttribute("data-peer"))
      || route;
    const path = location.pathname.toLowerCase();
    const isTelegramWeb = /^\/(a|k)(\/|$)/.test(path) || location.hostname === "web.telegram.org";
    if (!isTelegramWeb) return null;
    return { id: String(peerId), name, avatarUrl };
  }

  function getActiveSearch() {
    const fields = Array.from(document.querySelectorAll("input,textarea,[contenteditable='true']"));
    const field = fields.find(node => {
      const hint = [
        node.getAttribute("placeholder"), node.getAttribute("aria-label"),
        node.getAttribute("data-placeholder"), node.id, node.className
      ].join(" ").toLowerCase();
      return /search|بحث/.test(hint);
    });
    const query = field && (field.value || field.innerText || field.textContent || "").trim();
    const url = location.pathname + location.search + location.hash;
    return {
      query: query || queryFrom(url),
      routeSearch: /search/i.test(url),
      field
    };
  }

  function isSearchField(node) {
    if (!node || !node.getAttribute) return false;
    const hint = [
      node.getAttribute("placeholder"), node.getAttribute("aria-label"),
      node.getAttribute("data-placeholder"), node.id, node.className
    ].join(" ").toLowerCase();
    return /search|بحث/.test(hint);
  }

  function makeRequest(method, args) {
    return new Promise(resolve => {
      if (!nativeBridge || typeof nativeBridge.postMessage !== "function") {
        sendNative("diagnostic", { state: "channel-bridge-missing" });
        resolve(null);
        return;
      }
      const id = "tg_" + (++serial) + "_" + Date.now();
      const timer = setTimeout(() => {
        pending.delete(id);
        sendNative("diagnostic", { state: "channel-request-timeout" });
        resolve(null);
      }, 25000);
      pending.set(id, result => {
        clearTimeout(timer);
        resolve(result);
      });
      if (method === "channel") {
        sendNative("diagnostic", { state: "channel-request-sent" });
      }
      if (!sendNative(method, Object.assign({ id }, args))) {
        clearTimeout(timer);
        pending.delete(id);
        sendNative("diagnostic", { state: "channel-bridge-missing" });
        resolve(null);
      }
    });
  }

  function onDecision(id, result) {
    const resolve = pending.get(id);
    if (!resolve) return;
    pending.delete(id);
    resolve(result || null);
  }

  async function checkSearch(query) {
    const clean = String(query || "").trim();
    if (!clean) return false;
    if (clean.length > 120) {
      sendNative("notice", { message: "عبارة البحث طويلة جدًا؛ تم منعها." });
      return false;
    }
    if (clean === approvedSearch) return true;
    if (searchChecks.has(clean)) return searchChecks.get(clean);
    const check = (async () => {
      const result = await makeRequest("search", { query: clean });
      const allowed = !!(result && result.allowed === true);
      if (allowed) {
        approvedSearch = clean;
      } else {
        sendNative("notice", {
          message: result && result.reason
            ? String(result.reason).slice(0, 180) : "تم منع عبارة البحث أو تعذر فحصها."
        });
      }
      return allowed;
    })();
    searchChecks.set(clean, check);
    try {
      return await check;
    } finally {
      searchChecks.delete(clean);
    }
  }

  async function scanPeer() {
    const search = getActiveSearch();
    if (search.routeSearch && !search.query) {
      visiblePeer = "unknown-search";
      setHidden(true, blockedText);
      return;
    }
    if (search.query) {
      setHidden(true, blockedText);
      if (!(await checkSearch(search.query))) {
        visiblePeer = "blocked-search:" + search.query;
        setHidden(true, blockedText);
        return;
      }
      const currentSearch = getActiveSearch();
      if (currentSearch.query && currentSearch.query !== search.query) {
        scheduleScan();
        return;
      }
    }
    const peer = getPeer();
    if (!peer) {
      if (isAuthenticationScreen()) {
        if (checkingPeer) {
          scanGeneration++;
          checkingPeer = "";
        }
        blockedPeer = "";
        visiblePeer = "authentication";
        sendDiagnostic("auth-screen");
        setHidden(false, "");
        return;
      }
      const home = document.querySelector(
        ".chatlist-container,.chat-list,.chatlist,#column-left,.folders-tabs,.sidebar-left,"
          + ".sidebar .chatlist-chat,[data-testid='chat-list']"
      );
      const conversation = document.querySelector(
        ".chat-info-container,.messages-container,.messages-list,.bubbles,.bubbles-inner,.MessageList"
      );
      const routeHash = String(location.hash || "");
      const state = home && !conversation && !routeHash ? "home" : "unknown";
      if (state === "home") {
        if (checkingPeer) {
          scanGeneration++;
          checkingPeer = "";
        }
        blockedPeer = "";
        if (visiblePeer !== "home") {
          visiblePeer = "home";
          setHidden(false, "");
        }
        return;
      }
      const routePath = String(location.pathname || "").toLowerCase();
      const hasLoginHash = !routeHash
        || /^#\/?(login|auth|qr|phone)(?:[/?].*)?$/i.test(routeHash);
      const telegramLoginRoute = (routePath === "/" || /^\/(a|k)\/?$/.test(routePath))
        && hasLoginHash;
      if (telegramLoginRoute && !search.query && !search.routeSearch) {
        if (checkingPeer) {
          scanGeneration++;
          checkingPeer = "";
        }
        blockedPeer = "";
        visiblePeer = "telegram-variant-loading";
        sendDiagnostic("login-route-loading");
        setHidden(true, "جارٍ التحقق من شاشة تسجيل الدخول...");
        return;
      }
      sendDiagnostic("blank-or-unknown-dom");
      if (visiblePeer === state && !checkingPeer) return;
      if (checkingPeer) {
        scanGeneration++;
        checkingPeer = "";
      }
      visiblePeer = state;
      setHidden(state !== "home", state === "home" ? "" : blockedText);
      return;
    }
    const fingerprint = peer.id + "|" + peer.name;
    if (fingerprint === visiblePeer || fingerprint === checkingPeer || fingerprint === blockedPeer) return;
    const requestGeneration = ++scanGeneration;
    checkingPeer = fingerprint;
    visiblePeer = "";
    setHidden(true, blockedText);
    const result = await makeRequest("channel", {
      channelId: peer.id,
      name: peer.name,
      avatarUrl: peer.avatarUrl
    });
    if (requestGeneration !== scanGeneration) {
      scheduleScan();
      return;
    }
    checkingPeer = "";
    const currentPeer = getPeer();
    if (!currentPeer || currentPeer.id + "|" + currentPeer.name !== fingerprint) {
      scheduleScan();
      return;
    }
    if (result && result.allowed === true) {
      visiblePeer = fingerprint;
      setHidden(false, "");
    } else {
      blockedPeer = fingerprint;
      const message = result && result.reason
        ? String(result.reason).slice(0, 180) : blockedText;
      setHidden(true, message);
    }
  }

  function scheduleScan() {
    clearTimeout(scanTimer);
    scanTimer = setTimeout(scanPeer, 180);
  }

  function queryFrom(value) {
    if (!value) return "";
    try {
      const url = new URL(String(value), location.href);
      const candidates = [url.search, url.hash.replace(/^#/, "")];
      for (const candidate of candidates) {
        const params = new URLSearchParams(candidate);
        for (const [key, entry] of params.entries()) {
          if (/query|search|q/i.test(key) && entry.trim()) return entry.trim();
        }
      }
    } catch (_) {
    }
    try {
      const params = new URLSearchParams(value);
      for (const [key, entry] of params.entries()) {
        if (/query|search|q/i.test(key) && entry.trim()) return entry.trim();
      }
      const json = JSON.parse(value);
      for (const key of ["query", "q", "search", "text"]) {
        if (typeof json[key] === "string" && json[key].trim()) return json[key].trim();
      }
    } catch (_) {
      const match = String(value).match(/(?:query|search|q)["'=:\s]+([^&"'{}]{1,2048})/i);
      if (match) return decodeURIComponent(match[1].replace(/\+/g, " "));
    }
    return "";
  }

  function isSearchRequest(url, body) {
    return /(?:search|messages\.search|contacts\.search)/i.test(String(url || ""))
      || /(?:search|messages\.search|contacts\.search)/i.test(String(body || ""));
  }

  function installSearchNetworkGate() {
    if (window.fetch) {
      const originalFetch = window.fetch.bind(window);
      window.fetch = async function (input, init) {
        const url = typeof input === "string" ? input : input && input.url;
        const body = init && typeof init.body === "string" ? init.body : "";
        if (isSearchRequest(url, body)) {
          const query = queryFrom(url) || queryFrom(body);
          if (!query) {
            sendNative("notice", { message: "تعذر قراءة عبارة البحث؛ تم منعها." });
            throw new Error("Unrecognized Telegram search request blocked");
          }
          if (!(await checkSearch(query))) throw new Error("Telegram search blocked by content gate");
        }
        return originalFetch(input, init);
      };
    }
    const XHR = window.XMLHttpRequest;
    if (XHR && XHR.prototype && !XHR.prototype.__muslimMediaGate) {
      const originalOpen = XHR.prototype.open;
      const originalSend = XHR.prototype.send;
      XHR.prototype.open = function (method, url) {
        this.__mmUrl = String(url || "");
        return originalOpen.apply(this, arguments);
      };
      XHR.prototype.send = function (body) {
        if (!isSearchRequest(this.__mmUrl, body)) return originalSend.apply(this, arguments);
        const xhr = this;
        const args = arguments;
        const query = queryFrom(this.__mmUrl) || queryFrom(body);
        if (!query) {
          sendNative("notice", { message: "تعذر قراءة عبارة البحث؛ تم منعها." });
          throw new Error("Unrecognized Telegram search request blocked");
        }
        checkSearch(query).then(allowed => {
          if (allowed) originalSend.apply(xhr, args);
        });
      };
      XHR.prototype.__muslimMediaGate = true;
    }
  }

  function interceptSearchUi(event) {
    const eventTarget = event.target;
    const target = eventTarget && eventTarget.matches
      && eventTarget.matches("input,textarea,[contenteditable='true']")
      ? eventTarget
      : eventTarget && eventTarget.querySelector
        ? eventTarget.querySelector("input,textarea,[contenteditable='true']")
        : null;
    if (!target) return;
    if (target.dataset.mmGateApproved === "1") {
      delete target.dataset.mmGateApproved;
      return;
    }
    const hint = [
      target.getAttribute("placeholder"), target.getAttribute("aria-label"),
      target.getAttribute("data-placeholder"), target.id, target.className
    ].join(" ").toLowerCase();
    if (!/search|بحث/.test(hint)) return;
    const query = target.value || target.innerText || target.textContent || "";
    if (!query.trim()) return;
    event.preventDefault();
    event.stopImmediatePropagation();
    setHidden(true, "يتم فحص عبارة البحث قبل إرسالها...");
    checkSearch(query).then(allowed => {
      if (!allowed) {
        setHidden(false, "");
        return;
      }
      setHidden(false, "");
      target.dataset.mmGateApproved = "1";
      if (target.form) target.form.requestSubmit();
      else target.dispatchEvent(new KeyboardEvent("keydown", {
        key: "Enter", code: "Enter", bubbles: true, cancelable: true
      }));
      setTimeout(() => {
        delete target.dataset.mmGateApproved;
        scheduleScan();
      }, 350);
    });
  }

  function gateSearchInput(event) {
    const target = event.target;
    if (!target || !target.matches || !target.matches("input,textarea,[contenteditable='true']")) return;
    if (!isSearchField(target) || event.key !== "Enter") return;
    if (target.dataset.mmGateApproved === "1") {
      delete target.dataset.mmGateApproved;
      return;
    }
    interceptSearchUi(event);
  }

  function gateSearchInputChange(event) {
    const target = event.target;
    if (!target || !target.matches || !target.matches("input,textarea,[contenteditable='true']")
        || !isSearchField(target)) return;
    const query = String(target.value || target.innerText || target.textContent || "").trim();
    if (!query) return;
    if (replayedInputs.get(target) === query) {
      replayedInputs.delete(target);
      return;
    }
    event.preventDefault();
    event.stopImmediatePropagation();
    clearTimeout(inputTimers.get(target));
    const timer = setTimeout(() => {
      checkSearch(query).then(allowed => {
        const current = String(target.value || target.innerText || target.textContent || "").trim();
        if (!allowed || current !== query) return;
        replayedInputs.set(target, query);
        target.dispatchEvent(new Event("input", { bubbles: true }));
      });
    }, 300);
    inputTimers.set(target, timer);
  }

  function install() {
    if (!document.documentElement || !nativeBridge
        || typeof nativeBridge.postMessage !== "function") {
      setHidden(true, blockedText);
      return;
    }
    setHidden(true, blockedText);
    installSearchNetworkGate();
    document.addEventListener("input", gateSearchInputChange, true);
    document.addEventListener("keydown", gateSearchInput, true);
    document.addEventListener("submit", interceptSearchUi, true);
    document.addEventListener("click", event => {
      const target = event.target && event.target.closest
        ? event.target.closest("a,button,[role='button'],.chatlist-chat") : null;
      if (target && /(?:t\.me|telegram\.me)/i.test(target.href || "")) {
        event.preventDefault();
        event.stopImmediatePropagation();
        scanGeneration++;
        checkingPeer = "";
        visiblePeer = "";
        setHidden(true, blockedText);
        sendNative("openLink", { url: target.href });
        return;
      }
      const searchControl = event.target && event.target.closest
        ? event.target.closest("button,[role='button'],.search-button,.SearchButton,.btn-icon,"
          + "[data-testid*='search' i],[aria-label*='search' i]") : null;
      const activeSearch = getActiveSearch();
      const controlHint = searchControl ? [
        searchControl.getAttribute("aria-label"), searchControl.getAttribute("title"),
        searchControl.getAttribute("data-testid"), searchControl.className, searchControl.id
      ].join(" ").toLowerCase() : "";
      if (searchControl && /search|بحث/.test(controlHint)
          && activeSearch.field && activeSearch.query) {
        const searchField = activeSearch.field;
        const query = String(searchField.value || searchField.innerText
          || searchField.textContent || "").trim();
        if (query && searchControl.dataset.mmGateApproved !== query) {
          event.preventDefault();
          event.stopImmediatePropagation();
          setHidden(true, "يتم فحص عبارة البحث قبل إرسالها...");
          checkSearch(query).then(allowed => {
            if (!allowed) {
              setHidden(false, "");
              return;
            }
            setHidden(false, "");
            searchControl.dataset.mmGateApproved = query;
            searchControl.click();
            setTimeout(() => delete searchControl.dataset.mmGateApproved, 350);
          });
          return;
        }
        if (searchControl.dataset.mmGateApproved) delete searchControl.dataset.mmGateApproved;
      }
      if (target && target.closest
          && target.closest(".chatlist-container,#column-left,.chat-list,.sidebar-left")) {
        scanGeneration++;
        checkingPeer = "";
        visiblePeer = "";
        blockedPeer = "";
        setHidden(true, blockedText);
        scheduleScan();
      }
    }, true);
    const originalPush = history.pushState;
    const originalReplace = history.replaceState;
    history.pushState = function () {
      scanGeneration++;
      checkingPeer = "";
      visiblePeer = "";
      blockedPeer = "";
      setHidden(true, blockedText);
      const result = originalPush.apply(this, arguments);
      scheduleScan();
      return result;
    };
    history.replaceState = function () {
      scanGeneration++;
      checkingPeer = "";
      visiblePeer = "";
      blockedPeer = "";
      setHidden(true, blockedText);
      const result = originalReplace.apply(this, arguments);
      scheduleScan();
      return result;
    };
    window.addEventListener("hashchange", () => {
      scanGeneration++;
      checkingPeer = "";
      visiblePeer = "";
      blockedPeer = "";
      setHidden(true, blockedText);
      scheduleScan();
    });
    const observer = new MutationObserver(scheduleScan);
    observer.observe(document.documentElement, { subtree: true, childList: true, characterData: true });
    window.muslimTelegramGate = {
      installed: true,
      onDecision,
      rescan: scheduleScan
    };
    scheduleScan();
  }

  window.muslimTelegramGate = { installed: true, onDecision, rescan: scheduleScan };
  install();
})();
