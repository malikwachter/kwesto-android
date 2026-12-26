package de.kwesto

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import de.kwesto.data.Jump
import de.kwesto.data.offeredJumps
import de.kwesto.data.sharedJump
import de.kwesto.data.shortcutJump

/**
 * The shortcuts on the app icon (long press), "share to Kwesto" and the Quick Settings tile. All only exist when the
 * server's page can do the jump (see data/Jump.kt): an older server has none of them, without a word.
 */
object AppShortcuts {
    /** The action of the shortcuts' intents; the jump is in [EXTRA_GO]. */
    private const val ACTION_JUMP = "de.kwesto.action.JUMP"
    private const val EXTRA_GO = "go"
    /** "Kwesto idea" in the share sheet: the intent keeps the name that was picked there. */
    private const val IDEA_TARGET = "de.kwesto.IdeaTarget"
    /** Set by a shortcut, not by a tapped reminder: only shortcuts are reported to the launcher. */
    private const val EXTRA_SHORTCUT = "shortcut"
    /**
     * Proof that an intent comes from the app itself: a random value only this process knows.
     * Another app can send any action and extras to GameActivity (it is the launcher's door), but
     * it can't guess this, so it can't start an inner jump like "close". Used right away in the same
     * process (window → game), so a new value after a restart does no harm.
     */
    private const val EXTRA_INNER = "inner"
    private val INNER_PROOF = java.util.UUID.randomUUID().toString()

    /** Opens Kwesto at one part of the page (`#go=…`): for the shortcuts and for tapped reminders. */
    fun jumpIntent(context: Context, go: String): Intent =
        Intent(ACTION_JUMP).setClass(context, GameActivity::class.java).putExtra(EXTRA_GO, go)

    /** Like [jumpIntent], for a jump only the app's own windows may start (data/Jump.kt, INNER_JUMPS). */
    fun innerJumpIntent(context: Context, go: String): Intent =
        jumpIntent(context, go).putExtra(EXTRA_INNER, INNER_PROOF)

    @Volatile private var lastListed: List<String>? = null

    /** The app's icon changed (AppIcon): the shortcuts belong to the launcher entry, so they are made anew. */
    fun again(context: Context) {
        lastListed?.let { update(context, it) }
    }

    private val LABELS = mapOf(
        "new" to R.string.shortcut_new,
        "idea" to R.string.shortcut_idea,
        "today" to R.string.shortcut_today,
        "battle" to R.string.shortcut_battle,
    )

    /**
     * The page said which jumps it knows (`globalThis.kwestoJumps`, an empty list for an older
     * server): shortcuts for those, and the share targets only if it knows "new" and "idea" (server 0.15+).
     * Dynamic shortcuts (made here, not in a file of the APK), so they can also go away again.
     */
    fun update(context: Context, listed: List<String>) {
        lastListed = listed
        val jumps = offeredJumps(listed)
        val icon = AppIcon.picture(context)
        val shortcuts = jumps.mapIndexed { rank, go ->
            ShortcutInfoCompat.Builder(context, go)
                .setShortLabel(context.getString(LABELS.getValue(go)))
                .setIcon(IconCompat.createWithResource(context, icon))
                .setRank(rank)
                .setIntent(jumpIntent(context, go).putExtra(EXTRA_SHORTCUT, true))
                .build()
        }
        ShortcutManagerCompat.setDynamicShortcuts(context, shortcuts)
        // The share targets are their own names for GameActivity in the manifest (an activity-alias each),
        // switched off there; on here only when the page can fill in a new quest or idea.
        // The same for the Quick Settings tile "New quest" (NewQuestTile.kt).
        val parts = listOf(
            "new" to ComponentName(context, "de.kwesto.ShareTarget"),
            "idea" to ComponentName(context, IDEA_TARGET),
            "new" to ComponentName(context, NewQuestTile::class.java),
        )
        for ((go, part) in parts) {
            val state = if (go in jumps) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                        else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            if (context.packageManager.getComponentEnabledSetting(part) != state) {
                context.packageManager.setComponentEnabledSetting(part, state, PackageManager.DONT_KILL_APP)
            }
        }
    }

    /**
     * What an intent that started the app asks for: a shortcut, or text shared from another app.
     * Anything else (the normal start from the icon): null. The shared text comes from another app:
     * it is only put into the form, as text, and the player decides.
     */
    fun jumpOf(context: Context, intent: Intent?): Jump? = when (intent?.action) {
        // Told to the launcher (on the phone, nothing leaves it): it may sort the shortcuts by use.
        ACTION_JUMP -> shortcutJump(intent.getStringExtra(EXTRA_GO), inner = intent.getStringExtra(EXTRA_INNER) == INNER_PROOF)
            ?.also { if (intent.getBooleanExtra(EXTRA_SHORTCUT, false)) ShortcutManagerCompat.reportShortcutUsed(context, it.go) }
        Intent.ACTION_SEND -> runCatching {
            sharedJump(
                intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT)?.toString(),
                intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString(),
                go = if (intent.component?.className == IDEA_TARGET) "idea" else "new",
            )
        }.getOrNull()
        else -> null
    }
}
