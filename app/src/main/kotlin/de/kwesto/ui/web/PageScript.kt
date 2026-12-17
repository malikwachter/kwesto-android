package de.kwesto.ui.web

/**
 * Put into the server's page after it has loaded. It talks to the app through `KwestoApp`
 * (WebViewCompat.addWebMessageListener, only for the server's own origin) and sends three things:
 *
 * - "logged-out": the page's own login form shows (logged out in ⚙, or the login ran out).
 *   The app then shows its native login instead.
 * - "theme-color": the page's color scheme changed; the app colors the area behind the status bar.
 * - "download": the game's export. The page saves it with a Blob link, which a WebView can't
 *   download; the file goes to the app as Base64, the app asks where to save it.
 * - "jumps": which `/#go=…` jumps the page knows (`globalThis.kwestoJumps`), an empty list for an
 *   older server. The app offers its shortcuts and "share to Kwesto" only for those.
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

  const jumps = globalThis.kwestoJumps;
  send({ type: "jumps", list: Array.isArray(jumps) ? jumps.filter((j) => typeof j === "string") : [] });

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
