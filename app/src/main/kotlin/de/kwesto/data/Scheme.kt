package de.kwesto.data

/**
 * The server's color schemes (style.css, html[data-theme]), by the same ids. The page tells the app
 * which one it shows (`{"type": "scheme", ...}` in the bridge), so the native screens match.
 * The colors themselves are in ui/theme/Theme.kt (SchemeColors).
 */
val SCHEMES: List<String> = listOf(
    "glut", "dark", "light", "contrast", "forest", "ocean",
    "rubin", "verlies", "arcade", "handheld", "siegel", "kohle",
)

/** Glut is the server's default for new accounts. Used when nothing is known yet. */
const val DEFAULT_SCHEME = "glut"

/**
 * A scheme id from the page or from the saved copy. Anything unknown or missing becomes Glut,
 * so an older server (which never says a scheme) and a newer scheme this app doesn't know both work.
 */
fun schemeOrDefault(id: String?): String = if (id != null && id in SCHEMES) id else DEFAULT_SCHEME
