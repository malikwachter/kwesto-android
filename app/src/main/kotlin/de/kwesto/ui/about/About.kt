package de.kwesto.ui.about

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.net.toUri
import de.kwesto.BuildConfig
import de.kwesto.R
import de.kwesto.ui.theme.Kwesto
import de.kwesto.ui.theme.KwestoTheme
import de.kwesto.ui.theme.PixelButton
import de.kwesto.ui.theme.PixelCard
import de.kwesto.ui.theme.PixelLink
import de.kwesto.ui.web.openOutside

/**
 * A library inside the APK, its license's name as shown and the license's text (a file in
 * assets/licenses, without ".txt").
 */
private class Library(val name: String, val url: String, val licenseName: String = "Apache-2.0", val license: String = APACHE)

private const val GPL = "gpl-3.0"
private const val APACHE = "apache-2.0"

/**
 * Everything the release build puts into the APK besides the app's own code (see
 * `./gradlew :app:dependencies --configuration releaseRuntimeClasspath`). Mostly Apache-2.0; each
 * license's text comes along in assets/licenses. A new library goes here too (docs/development.md).
 */
private val LIBRARIES = listOf(
    Library("AndroidX & Jetpack Compose", "https://developer.android.com/jetpack/androidx"),
    // Reminders in the background (with Room and SQLite from AndroidX inside).
    Library("AndroidX WorkManager", "https://developer.android.com/jetpack/androidx/releases/work"),
    // Pull to refresh over the game.
    Library("AndroidX SwipeRefreshLayout", "https://developer.android.com/jetpack/androidx/releases/swiperefreshlayout"),
    // The home screen widget "right now".
    Library("Jetpack Glance", "https://developer.android.com/jetpack/androidx/releases/glance"),
    // A copy inside DataStore and Glance (their "external-protobuf"), BSD, not Apache.
    Library("Protocol Buffers", "https://protobuf.dev", "BSD-3-Clause", "bsd-3-clause-protobuf"),
    Library("Kotlin standard library", "https://kotlinlang.org"),
    Library("kotlinx.coroutines", "https://github.com/Kotlin/kotlinx.coroutines"),
    Library("Okio", "https://square.github.io/okio/"),
    Library("JSpecify", "https://jspecify.dev"),
    Library("Guava ListenableFuture", "https://github.com/google/guava"),
)

/**
 * "About": the app's license (GPL-3.0-or-later, without warranty), where its source code is and
 * the libraries it contains with their licenses. Opened from the login screen's version line and
 * from the app version in the page's ⚙.
 */
@Composable
fun AboutDialog(onDismiss: () -> Unit) {
    var license by rememberSaveable { mutableStateOf<String?>(null) }
    Dialog(onDismissRequest = { if (license != null) license = null else onDismiss() }) {
        PixelCard(Modifier.widthIn(max = 480.dp).fillMaxWidth()) {
            val shown = license
            if (shown == null) AboutContent(onLicense = { license = it }, onClose = onDismiss)
            else LicenseText(shown, onBack = { license = null })
        }
    }
}

@Composable
private fun AboutContent(onLicense: (String) -> Unit, onClose: () -> Unit) {
    val c = Kwesto.colors
    val context = LocalContext.current
    Column(
        Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(stringResource(R.string.about_title).uppercase(), style = MaterialTheme.typography.titleMedium, color = c.gold)
        Text("Kwesto Android ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyMedium, color = c.text)
        Text(stringResource(R.string.about_license), style = MaterialTheme.typography.bodySmall, color = c.text)
        Row {
            PixelLink(stringResource(R.string.about_source), { openOutside(context, BuildConfig.SOURCE_URL.toUri()) })
            PixelLink(stringResource(R.string.about_read_license), { onLicense(GPL) })
        }
        Text(stringResource(R.string.about_libraries).uppercase(), style = MaterialTheme.typography.labelLarge, color = c.gold)
        Text(stringResource(R.string.about_libraries_hint), style = MaterialTheme.typography.bodySmall, color = c.muted)
        LIBRARIES.forEach { library ->
            Column {
                Text(library.name, style = MaterialTheme.typography.bodyMedium, color = c.text)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PixelLink(library.licenseName, { onLicense(library.license) })
                    PixelLink(stringResource(R.string.about_website), { openOutside(context, library.url.toUri()) })
                }
            }
        }
        PixelButton(stringResource(R.string.about_close), onClose, Modifier.fillMaxWidth())
    }
}

/** The whole license text from the APK, in a fixed-width font like the file. */
@Composable
private fun LicenseText(name: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val text = remember(name) {
        runCatching { context.assets.open("licenses/$name.txt").bufferedReader().use { it.readText() } }.getOrDefault("")
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text,
            modifier = Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()).padding(end = 4.dp),
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            color = Kwesto.colors.text,
        )
        PixelButton(stringResource(R.string.about_back), onBack, Modifier.fillMaxWidth())
    }
}

@Preview
@Composable
private fun AboutPreview() = KwestoTheme(dark = true) {
    PixelCard { AboutContent(onLicense = {}, onClose = {}) }
}
