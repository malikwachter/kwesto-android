package de.kwesto.ui.web

/**
 * Put into the server's page after it has loaded. It talks to the app through `KwestoApp`
 * (WebViewCompat.addWebMessageListener, only for the server's own origin) and sends these things:
 *
 * - "logged-out": the page's own login form shows (logged out in its settings, or the login ran out),
 *   or "Log out" found no server. The app then forgets the login and shows its native login instead.
 * - "theme-color": the page's color scheme changed; the app colors the area behind the status bar.
 * - "scheme": which color scheme the page shows (`html[data-theme]`, e.g. "glut"); the app draws its
 *   own screens in it (data/Scheme.kt). Read from the page itself, so older servers work too
 *   (their "lava" becomes Glut, like on the server); a page without the attribute sends nothing.
 * - "download": the game's export. The page saves it with a Blob link, which a WebView can't
 *   download; the file goes to the app as Base64, the app asks where to save it.
 * - "jumps": which `/#go=…` jumps the page knows (`globalThis.kwestoJumps`), an empty list for an
 *   older server. The app offers its shortcuts and "share to Kwesto" only for those.
 *
 * - "changed": the page saved something (a successful POST to `/api/…`, at most one message per
 *   2 seconds). The app asks for the reminders again (reminders/Reminding.kt).
 * - "reach": the page's calls to /api/… got an answer (`ok: true`) or failed without one (`ok: false`,
 *   `since` = the time of the last answer). An answer the service worker kept (X-Kwesto-Stored) counts
 *   as none, `since` is then when it was stored. So does one a proxy gives in Kwesto's place (noServer in
 *   data/Offline.kt). Only changes. The app shows its offline bar.
 * - "no-game": the start page isn't Kwesto's: a proxy answered for it while Kwesto restarts. The app hides it
 *   behind its card and looks for the server. Nothing else of this script runs there.
 * - "pull": at each touch, whether pulling down there may reload the page (`ok`): not in an open
 *   popup or menu, the battle, or a box that is scrolled. Only changes.
 * - "pet": at a touch, whose pet it is (`hero`: `pet` and `egg` as in /api/widget's hero), from the page's
 *   `globalThis.kwestoPet` (server 0.16+). Pull to refresh shows it (ui/web/PetRefresh.kt). Only changes.
 *
 * - "shown": the game has been drawn for the first time (the page's frame `#app` starts hidden). The app's
 *   start screen goes then (ui/start/StartHero.kt).
 * - "open": something the page closes on back is open or not (a popup, the ☰ menu, the battle), or its
 *   settings can go one step back (server 0.13+, `globalThis.kwestoCanGoBack`);
 *   only with a server that has `globalThis.kwestoBack` (0.10+). Only changes.
 *
 * It also leaves `globalThis.__kwestoCovered()` for the app: true while a popup or menu is open
 * (the app then doesn't reload the page by itself, something typed would be lost).
 *
 * One thing it does itself: once the keyboard has opened, it scrolls the field being typed in back
 * into view.
 *
 * Else it only watches and reports, it changes nothing in the game, and does nothing if the bridge
 * is missing (old WebView).
 */
internal const val PAGE_SCRIPT = """
(() => {
  if (window.__kwestoApp || !window.KwestoApp) return;
  window.__kwestoApp = true;
  const send = (message) => KwestoApp.postMessage(JSON.stringify(message));

  const login = document.getElementById("login");
  const game = document.getElementById("app");
  // Every version's start page has both. Without them it is a proxy's error page, also one an older service
  // worker has kept. Its other pages (the guide for own CSS) have neither, but another address.
  if (location.pathname === "/" && !login && !game) return send({ type: "no-game" });

  if (login) {
    const check = () => { if (!login.hidden) send({ type: "logged-out" }); };
    new MutationObserver(check).observe(login, { attributes: true, attributeFilter: ["hidden"] });
    check();
  }

  // Told after the next drawn picture, so no blank page shows in between; a page nobody sees draws none.
  const tellShown = () => {
    const tell = () => send({ type: "shown" });
    if (document.hidden) tell(); else requestAnimationFrame(() => requestAnimationFrame(tell));
  };
  if (!game?.hidden) tellShown();
  else {
    const watch = new MutationObserver(() => { if (!game.hidden) { watch.disconnect(); tellShown(); } });
    watch.observe(game, { attributes: true, attributeFilter: ["hidden"] });
  }

  const meta = document.querySelector('meta[name="theme-color"]');
  if (meta) {
    const color = () => send({ type: "theme-color", color: meta.content });
    new MutationObserver(color).observe(meta, { attributes: true, attributeFilter: ["content"] });
    color();
  }

  const root = document.documentElement;
  const scheme = () => { if (root.dataset.theme) send({ type: "scheme", scheme: root.dataset.theme }); };
  new MutationObserver(scheme).observe(root, { attributes: true, attributeFilter: ["data-theme"] });
  scheme();

  const jumps = globalThis.kwestoJumps;
  send({ type: "jumps", list: Array.isArray(jumps) ? jumps.filter((j) => typeof j === "string") : [] });

  // Can the server be reached? Every answer of Kwesto to /api/… says yes (any status: 401 is an answer too),
  // a call that fails without one says no. Only changes are sent; "since" = the last answer.
  // An answer the service worker kept (server 0.10+, header X-Kwesto-Stored = when it was stored)
  // is no answer from the server: it says no, and "since" is the time it was stored.
  let reachable = null;
  let lastAnswer = 0;
  let sentSince = 0;
  const reach = (ok, stored = 0) => {
    if (ok) lastAnswer = Date.now();
    else if (stored > lastAnswer) lastAnswer = stored;
    if (ok === reachable && (ok || lastAnswer === sentSince)) return;
    reachable = ok;
    sentSince = lastAnswer;
    send({ type: "reach", ok, since: lastAnswer });
  };

  // Did Kwesto itself answer? The same rule as noServer in data/Offline.kt: a proxy's 502, 503, 504 or its own
  // 404 page are no answer from Kwesto. The page reads the answer too, so this reads a copy.
  const fromKwesto = async (response) => {
    if (response.ok) return (response.headers.get("Content-Type") || "").startsWith("application/json");
    if (response.status !== 404 && response.status < 500) return true;
    const body = await response.clone().json().catch(() => null);
    return String(body?.error || "").startsWith("error.");
  };

  // Something was saved (every change in the game is a POST to /api/…): the app asks for the
  // reminders again, so a daily's new time counts at once. Several saves in a row: one message.
  let changed = 0;
  const pageFetch = globalThis.fetch;
  globalThis.fetch = function (input, options) {
    const result = pageFetch.apply(this, arguments);
    const post = String(options?.method || "GET").toUpperCase() === "POST";
    const url = new URL(input instanceof Request ? input.url : String(input), location.href);
    if (url.origin === location.origin && url.pathname.startsWith("/api/")) {
      const noAnswer = () => {
        reach(false);
        // Logging out must work without the server too (a server gone for good): the app forgets the login.
        if (post && url.pathname === "/api/logout") send({ type: "logged-out" });
      };
      result.then(async (response) => {
        const stored = Number(response.headers.get("X-Kwesto-Stored")) || 0;
        if (stored) return reach(false, stored);
        if (!(await fromKwesto(response))) return noAnswer();
        reach(true);
        if (!post || !response.ok) return;
        clearTimeout(changed);
        changed = setTimeout(() => send({ type: "changed" }), 2000);
      }, (error) => {
        if (error?.name !== "AbortError") noAnswer();
      });
    }
    return result;
  };
  // The page's first calls may have run before this script: ask once now.
  globalThis.fetch("/api/logged-in", { cache: "no-store" }).catch(() => {});

  // Pull to refresh: only where pulling down means "the page", not a popup, the battle, the menu
  // or a box that scrolls by itself. Told at every touch, before the finger has moved far enough.
  const covered = () => {
    try { return !!document.querySelector("dialog[open], :popover-open"); }
    catch { return !!document.querySelector("dialog[open]"); }   // a WebView without popovers
  };
  globalThis.__kwestoCovered = covered;
  let pull = null;
  let pet = "";
  const tellPet = () => {
    let hero = null;
    try { hero = globalThis.kwestoPet?.(); } catch { }   // the game isn't there yet
    const text = hero ? JSON.stringify(hero) : "";
    if (text && text !== pet) { pet = text; send({ type: "pet", hero }); }
  };
  document.addEventListener("touchstart", (event) => {
    let ok = !covered();
    for (let el = event.target; ok && el instanceof Element && el !== document.documentElement; el = el.parentElement) {
      if (el.scrollTop > 0 || getComputedStyle(el).position === "fixed") ok = false;
    }
    if (ok !== pull) { pull = ok; send({ type: "pull", ok }); }
    if (ok) tellPet();
  }, { capture: true, passive: true });

  // The keyboard slides in and makes the page shorter step by step. The WebView scrolls the focused field
  // into view only once, at the start, so a field far down ends up covered: again when it has settled.
  let height = innerHeight;
  let settled = 0;
  addEventListener("resize", () => {
    clearTimeout(settled);
    settled = setTimeout(() => {
      const shorter = innerHeight < height;
      height = innerHeight;
      const field = document.activeElement;
      if (shorter && field?.matches("input, textarea, select, [contenteditable]")) field.scrollIntoView({ block: "nearest" });
    }, 100);
  });

  // Back: is something open that the page closes itself (server 0.10+, globalThis.kwestoBack)? Then the
  // app's back asks the page first; with nothing open Android's own back (and its preview) stays.
  if (typeof globalThis.kwestoBack === "function") {
    const battle = document.getElementById("battle");
    let open = null;
    const tellOpen = () => {
      const now = covered() || (battle !== null && !battle.hidden) || globalThis.kwestoCanGoBack?.() === true;
      if (now !== open) { open = now; send({ type: "open", open: now }); }
    };
    new MutationObserver(tellOpen).observe(document.body, { subtree: true, attributes: true, attributeFilter: ["open", "hidden"] });
    document.addEventListener("toggle", tellOpen, true);   // the ☰ popover; "toggle" doesn't bubble, capture sees it
    // Server 0.13+: the settings have steps on a narrow page (topic -> overview). The page says when they
    // changed; turning the phone may make it wide, then there are none.
    document.addEventListener("kwestoback", tellOpen);
    addEventListener("resize", tellOpen);
    tellOpen();
  }

  const blobs = new Map();
  const createUrl = URL.createObjectURL;
  URL.createObjectURL = function (object) {
    const url = createUrl.call(URL, object);
    if (object instanceof Blob) blobs.set(url, object);
    return url;
  };
  const revokeUrl = URL.revokeObjectURL;
  URL.revokeObjectURL = function (url) { blobs.delete(url); return revokeUrl.call(URL, url); };
  const click = HTMLAnchorElement.prototype.click;
  HTMLAnchorElement.prototype.click = function () {
    const blob = this.download ? blobs.get(this.href) : null;
    if (!blob) return click.call(this);
    const name = this.download;
    const reader = new FileReader();
    reader.onload = () => send({ type: "download", name, data: String(reader.result).split(",")[1] || "" });
    reader.readAsDataURL(blob);
  };
})();
"""

/**
 * The server answers again, but a popup is open in the page: no reload. The page asks once by
 * itself, through PAGE_SCRIPT's watched fetch, so it knows too and reports "reach" again on the next gap.
 * X-Kwesto-Wait (server 0.16+): the service worker waits for the real answer, a stored one would say "offline" again.
 */
internal const val PROBE_SCRIPT =
    """globalThis.fetch("/api/logged-in", { cache: "no-store", headers: { "X-Kwesto-Wait": "1" } }).catch(() => {});"""
