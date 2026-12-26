package de.kwesto.ui.accounts

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.kwesto.R
import de.kwesto.Switcher
import de.kwesto.SwitcherRow
import de.kwesto.data.Account
import de.kwesto.data.shortAddress
import de.kwesto.ui.theme.Kwesto
import de.kwesto.ui.theme.Pixel
import de.kwesto.ui.theme.PixelButton

/**
 * The account switcher (draft S3, decided 2026-12-25): a panel from below, at the thumb. A tap on a row
 * switches, a long press offers to remove the account from this phone. Back or a tap beside it closes it.
 */
@Composable
fun AccountSwitcher(state: Switcher, onPick: (Account) -> Unit, onAdd: () -> Unit, onRemove: (Account) -> Unit, onClose: () -> Unit) {
    val c = Kwesto.colors
    var removing by remember { mutableStateOf<Account?>(null) }
    Dialog(
        onDismissRequest = { if (removing != null) removing = null else onClose() },
        DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            // Beside the panel. TalkBack closes with back, it needs no nameless button over the whole screen.
            Box(Modifier.matchParentSize().clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClose))
            Column(
                Modifier.statusBarsPadding().widthIn(max = 480.dp).fillMaxWidth()
                    .clickable(remember { MutableInteractionSource() }, indication = null) {}   // a tap on the panel itself isn't beside it
                    .background(c.panel),
            ) {
                Box(Modifier.fillMaxWidth().height(Pixel.frame).background(c.frame))
                Column(
                    Modifier.verticalScroll(rememberScrollState()).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    when (val account = removing) {
                        null -> Accounts(state, onPick, onAdd, onHold = { removing = it })
                        else -> Remove(account, onRemove = {
                            removing = null
                            onRemove(account)
                        }, onCancel = { removing = null })
                    }
                }
            }
        }
    }
}

@Composable
private fun Accounts(state: Switcher, onPick: (Account) -> Unit, onAdd: () -> Unit, onHold: (Account) -> Unit) {
    Title(stringResource(if (state.loggedOut) R.string.accounts_logged_out else R.string.accounts_title))
    state.rows.forEach { AccountRow(it, { onPick(it.account) }, { onHold(it.account) }) }
    if (state.canAdd) PixelButton(stringResource(R.string.accounts_add), onAdd, Modifier.fillMaxWidth())
}

@Composable
private fun Title(text: String) = Text(text.uppercase(), style = MaterialTheme.typography.titleMedium, color = Kwesto.colors.gold)

@Composable
private fun AccountRow(row: SwitcherRow, onClick: () -> Unit, onHold: () -> Unit) {
    val c = Kwesto.colors
    Row(
        Modifier.fillMaxWidth().background(c.night).border(Pixel.frame, if (row.playing) c.gold else c.frame)
            .combinedClickable(
                role = Role.Button, onLongClickLabel = stringResource(R.string.accounts_remove), onLongClick = onHold, onClick = onClick,
            )
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AccountImage(row.account.name, Modifier.size(28.dp).alpha(if (row.loggedOut) 0.45f else 1f))
        Column(Modifier.weight(1f)) {
            Text(row.account.name, style = MaterialTheme.typography.titleSmall, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                shortAddress(row.account.origin), style = MaterialTheme.typography.bodySmall, color = c.muted, maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val note = when {
                row.loggedOut -> stringResource(R.string.accounts_log_in_again)
                !row.playing && row.waiting > 0 -> pluralStringResource(R.plurals.accounts_waiting, row.waiting, row.waiting)
                else -> null
            }
            note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.gold) }
        }
        if (row.playing) {
            Text(stringResource(R.string.accounts_playing).uppercase(), style = MaterialTheme.typography.labelSmall, color = c.gold)
        }
    }
}

/** Asked before removing: what goes and what stays. */
@Composable
private fun Remove(account: Account, onRemove: () -> Unit, onCancel: () -> Unit) {
    val c = Kwesto.colors
    Title(stringResource(R.string.accounts_remove))
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AccountImage(account.name, Modifier.size(28.dp))
        Text(account.name, style = MaterialTheme.typography.titleSmall, color = c.text)
    }
    Text(stringResource(R.string.accounts_remove_hint), style = MaterialTheme.typography.bodyMedium, color = c.text)
    PixelButton(stringResource(R.string.accounts_remove_go), onRemove, Modifier.fillMaxWidth(), color = c.red)
    PixelButton(stringResource(R.string.later_cancel), onCancel, Modifier.fillMaxWidth(), color = c.panelLight, textColor = c.text)
}
