package de.kwesto.ui.web

/**
 * Put into the server's page after it has loaded. It talks to the app through `KwestoApp`
 * (WebViewCompat.addWebMessageListener, only for the server's own origin) and sends these things:
 *
 * - "logged-out": the page's own login form shows (logged out in its settings, or the login ran out).
 *   The app then shows its native login instead.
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
 *
 * It only watches and reports, it changes nothing in the game, and does nothing if the bridge
 * is missing (old WebView).
 */
internal const val PAGE_SCRIPT = """
(() => {
  if (window.__kwestoApp || !window.KwestoApp) return;
  window.__kwestoApp = true;
  const send = (message) => KwestoApp.postMessage(JSON.stringify(message));

  const login = document.getElementById("login");
  if (login) {
    const check = () => { if (!login.hidden) send({ type: "logged-out" }); };
    new MutationObserver(check).observe(login, { attributes: true, attributeFilter: ["hidden"] });
    check();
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

  // Something was saved (every change in the game is a POST to /api/…): the app asks for the
  // reminders again, so a daily's new time counts at once. Several saves in a row: one message.
  let changed = 0;
  const pageFetch = globalThis.fetch;
  globalThis.fetch = function (input, options) {
    const result = pageFetch.apply(this, arguments);
    const post = String(options?.method || "GET").toUpperCase() === "POST";
    const url = new URL(input instanceof Request ? input.url : String(input), location.href);
    if (post && url.origin === location.origin && url.pathname.startsWith("/api/")) {
      result.then((response) => {
        if (!response.ok) return;
        clearTimeout(changed);
        changed = setTimeout(() => send({ type: "changed" }), 2000);
      }, () => {});
    }
    return result;
  };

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
