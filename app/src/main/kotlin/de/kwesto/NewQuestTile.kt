package de.kwesto

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * The Quick Settings tile "New quest": opens Kwesto at the new quest's form (`#go=new`), like the
 * shortcut on the app icon. Only listed among the tiles while the server's page knows that jump
 * (AppShortcuts.update switches it on and off, like the share target); an older server: no tile.
 * The tile never makes a quest by itself, the player fills in the form and taps "Create".
 */
class NewQuestTile : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        // An action, not a switch: always "inactive", so it never looks like something is on.
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            label = getString(R.string.shortcut_new)
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        // On the lock screen the phone is unlocked first: the game must not open over it.
        if (isLocked) unlockAndRun(::open) else open()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")   // only used below Android 14, where it is the only way
    private fun open() {
        val intent = AppShortcuts.jumpIntent(this, "new").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            // From Android 14 on only a PendingIntent may start an activity from a tile.
            val pending = PendingIntent.getActivity(
                this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            startActivityAndCollapse(pending)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
