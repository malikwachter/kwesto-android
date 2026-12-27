package de.kwesto.reminders

import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.clearAndSetSemantics
import android.content.Intent
import android.os.Bundle
import android.text.format.DateFormat
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.lifecycleScope
import de.kwesto.AppShortcuts
import de.kwesto.R
import de.kwesto.data.AccountSettings
import de.kwesto.data.CheckOff
import de.kwesto.data.CheckOffAnswer
import de.kwesto.data.DayDone
import de.kwesto.data.RowStripe
import de.kwesto.data.RowTime
import de.kwesto.data.Settings
import de.kwesto.data.StickyItem
import de.kwesto.data.StickyMood
import de.kwesto.data.StickyView
import de.kwesto.data.battleEnd
import de.kwesto.data.groupRuns
import de.kwesto.data.rowStripe
import de.kwesto.data.rowTime
import de.kwesto.data.schemeOrDefault
import de.kwesto.data.stickyView
import de.kwesto.data.windowOpens
import de.kwesto.ui.theme.Hero
import de.kwesto.ui.theme.Kwesto
import de.kwesto.ui.theme.KwestoTheme
import de.kwesto.ui.theme.PAW
import de.kwesto.ui.theme.Pixel
import de.kwesto.ui.theme.PixelArt
import de.kwesto.ui.theme.PixelButton
import de.kwesto.ui.theme.PixelLink
import de.kwesto.ui.theme.SchemeShape
import de.kwesto.ui.theme.pixelFrame
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Date

/**
 * The window "right now": tapping the lasting notification shows its list (data/RightNow.kt), to
 * check dailies and to-dos off without loading the game. See-through like LaterActivity (the manifest
 * gives it the same theme), in the account's scheme. It shows the kept answer at once and asks the
 * server again behind it; every check-off asks again too, so the next quest moves up. Once all is
 * done it turns into the celebration. A locked phone is unlocked first: Android does that before it
 * opens an activity from a notification.
 */
class RightNowActivity : ComponentActivity() {
    private var view by mutableStateOf<StickyView?>(null)
    private lateinit var settings: AccountSettings   // whose list this window shows, for as long as it is open

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            settings = Settings(applicationContext).active()
            val scheme = Settings(applicationContext).loadScheme()?.let(::schemeOrDefault)
            view = stickyView(settings.loadReminders().answer, System.currentTimeMillis())
            if (!windowOpens(view)) return@launch openGame("today")   // changed since the notification
            setContent {
                KwestoTheme(scheme = scheme) {
                    view?.let { RightNowDialog(it, ::check, ::openGame, ::reload, ::finish) }
                }
            }
            Reminding.refresh(applicationContext)   // maybe checked off in the game meanwhile
            reload()
        }
    }

    /** The kept answer again (Reminding has just saved a new one). Nothing to show any more: gone. */
    private suspend fun reload() {
        val fresh = stickyView(settings.loadReminders().answer, System.currentTimeMillis())
        if (windowOpens(fresh)) view = fresh else if (fresh == null || fresh.mood != StickyMood.OPEN) finish()
    }

    /** On the list's game day: a window left open over the day change can't check off the new day's daily. */
    private suspend fun check(item: StickyItem): CheckOffAnswer {
        val quest = item.check ?: return CheckOffAnswer(CheckOff.FAILED)
        return Reminding.checkFromWindow(applicationContext, settings, quest, view?.sticky?.day)
    }

    private fun openGame(go: String) {
        startActivity(AppShortcuts.innerJumpIntent(this, go).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }
}

/** How long the checked row stays with its badge "+12 XP" before the next one moves up. */
private const val BADGE_MS = 1_500L

@Composable
private fun RightNowDialog(
    view: StickyView,
    onCheck: suspend (StickyItem) -> CheckOffAnswer,
    onOpen: (String) -> Unit,
    onReload: suspend () -> Unit,
    onClose: () -> Unit,
) {
    val c = Kwesto.colors
    Dialog(onDismissRequest = onClose) {
        Column(
            Modifier.widthIn(max = 480.dp).fillMaxWidth()
                .background(c.night).border(Pixel.frame, c.border).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (val done = view.sticky.done?.takeIf { view.mood == StickyMood.CELEBRATE }) {
                null -> QuestList(view, onCheck, onOpen, onReload)
                else -> Celebration(done, onOpen, onClose)
            }
        }
    }
}

@Composable
private fun ColumnScope.QuestList(
    view: StickyView,
    onCheck: suspend (StickyItem) -> CheckOffAnswer,
    onOpen: (String) -> Unit,
    onReload: suspend () -> Unit,
) {
    val c = Kwesto.colors
    val scope = rememberCoroutineScope()
    val badges = remember { mutableStateMapOf<Long, Int>() }   // checked just now: id → XP
    val gone = remember { mutableStateListOf<Long>() }          // checked and shown: not again, even offline
    val busy = remember { mutableStateListOf<Long>() }
    var error by remember { mutableStateOf<String?>(null) }
    val failed = stringResource(R.string.now_failed)
    val dayOver = stringResource(R.string.remind_done_day_over)
    val queued = stringResource(R.string.now_queued)
    // "in 20 min" counts down while the window is open
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(30_000)
            value = System.currentTimeMillis()
        }
    }

    fun check(item: StickyItem) {
        if (item.id in busy || item.id in badges) return   // one request per row
        busy += item.id
        error = null
        scope.launch {
            val answer = onCheck(item)
            busy -= item.id
            when (answer.result) {
                CheckOff.DONE -> {
                    badges[item.id] = answer.xp
                    delay(BADGE_MS)
                    gone += item.id
                    badges -= item.id
                    onReload()
                }
                CheckOff.DAY_OVER -> {
                    error = dayOver
                    onReload()
                }
                // No server: the tick waits (data/CheckQueue.kt), the row goes like a done one.
                CheckOff.QUEUED -> {
                    gone += item.id
                    error = queued
                }
                CheckOff.FAILED, CheckOff.OFFLINE -> error = failed
            }
        }
    }

    view.battleUntil?.let { BattleRow(it) { onOpen("battle") } }
    val items = view.sticky.items.filter { it.id !in gone }
    if (items.isNotEmpty()) {
        // Only the list scrolls (small phones, landscape), the button below stays in place.
        // weight(1f, fill = false): take the room that is left, but no more than the list needs.
        Column(Modifier.weight(1f, fill = false).fillMaxWidth().pixelFrame(c).verticalScroll(rememberScrollState())) {
            groupRuns(items).forEachIndexed { index, run ->
                Separator(run.group, line = index > 0)
                run.items.forEach { item ->
                    QuestRow(item, now, checked = item.id in badges, xp = badges[item.id], busy = item.id in busy) {
                        if (item.check != null) check(item) else onOpen("today")
                    }
                }
            }
        }
    }
    error?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = c.red) }
    view.sticky.more.takeIf { it > 0 }?.let {
        Text(
            pluralStringResource(R.plurals.now_more, it, it), Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.labelMedium, color = c.muted, textAlign = TextAlign.Center,
        )
    }
    PixelButton(stringResource(R.string.now_open_game), { onOpen("today") }, Modifier.fillMaxWidth())
}

/** The battle as its own line above the list, red like the game's battle banner. */
@Composable
private fun BattleRow(until: Long, onFight: () -> Unit) {
    val c = Kwesto.colors
    Row(
        Modifier.fillMaxWidth().heightIn(min = 44.dp).background(c.red).clickable(role = Role.Button, onClick = onFight)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.remind_sticky_battle, battleEnd(until, System.currentTimeMillis(), clock(until))), Modifier.weight(1f),
            style = MaterialTheme.typography.labelLarge, color = c.ink, fontWeight = FontWeight.Bold, maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            stringResource(R.string.remind_button_fight).uppercase(),
            Modifier.background(c.gold).padding(horizontal = 6.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelMedium, color = c.ink, fontWeight = FontWeight.Bold,
        )
    }
}

/** A tiny dotted line with the group's name ("overdue", "soon", …). The first group has no line. */
@Composable
private fun Separator(group: String, line: Boolean) {
    val c = Kwesto.colors
    val name = when (group) {
        "overdue" -> R.string.now_group_overdue
        "time" -> R.string.now_group_time
        "due" -> R.string.now_group_due
        "anytime" -> R.string.now_group_anytime
        else -> null
    }
    if (line) {
        Canvas(Modifier.fillMaxWidth().height(1.dp)) {
            drawLine(
                c.muted.copy(alpha = 0.5f), Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = size.height,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 3.dp.toPx())),
            )
        }
    }
    name?.let {
        Text(
            stringResource(it), Modifier.padding(start = 8.dp, top = 2.dp),
            style = MaterialTheme.typography.labelSmall, color = c.muted,
        )
    }
}

/**
 * One quest, about 30 dp high, the whole row tappable: a box to check it off (daily, to-do), or ▶ to
 * open the game (projects, milestones). Its time on the right, or the badge "+12 XP" once checked.
 */
@Composable
private fun QuestRow(item: StickyItem, now: Long, checked: Boolean, xp: Int?, busy: Boolean, onTap: () -> Unit) {
    val c = Kwesto.colors
    val stripe = rowStripe(item)
    val checkLabel = stringResource(R.string.now_check)
    val wishLabel = if (item.wish && !checked) stringResource(R.string.now_wish) else null   // the pet's
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 44.dp)   // easy to hit with a thumb (draft "tap areas" V1b)
            .clickable(enabled = !busy && !checked, role = Role.Button, onClick = onTap)
            .semantics { if (item.check != null) contentDescription = listOfNotNull("$checkLabel: ${item.title}", wishLabel).joinToString(", ") }
            .stripe(stripe)
            .padding(start = if (stripe == RowStripe.NONE) 8.dp else 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (item.check != null) PixelCheck(checked) else Text("▶", Modifier.width(16.dp).clearAndSetSemantics {}, color = c.gold, fontWeight = FontWeight.Bold)
        Text(
            item.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium, color = if (checked || busy) c.muted else c.text,
        )
        if (wishLabel != null) PixelArt(PAW, c.gold, Modifier.size(18.dp, 15.dp))
        if (checked) Badge(xp ?: 0) else rowTime(item, now)?.let { TimeText(it) }
    }
}

@Composable
private fun RowScope.TimeText(time: RowTime) {
    val c = Kwesto.colors
    val text = when (time) {
        is RowTime.Since -> stringResource(R.string.now_since, clock(time.time))
        is RowTime.DaysOver -> pluralStringResource(R.plurals.now_days_over, time.days, time.days)
        is RowTime.InMinutes -> pluralStringResource(R.plurals.now_in_minutes, time.minutes, time.minutes)
        is RowTime.At -> clock(time.time)
    }
    Text(text, style = MaterialTheme.typography.labelMedium, color = if (time.late) c.red else c.gold)
}

/** The small plaque after a check-off (no XP known, e.g. done before: no number). */
@Composable
private fun Badge(xp: Int) {
    val c = Kwesto.colors
    if (xp <= 0) return
    Text(
        stringResource(R.string.now_xp, xp), Modifier.background(c.gold).padding(horizontal = 5.dp, vertical = 1.dp),
        style = MaterialTheme.typography.labelSmall, color = c.ink, fontWeight = FontWeight.Bold,
    )
}

/** The game's quest box (style.css `.check`), small, in the scheme's shape: round for Siegel, thin for Kohle. */
@Composable
private fun PixelCheck(checked: Boolean) {
    val c = Kwesto.colors
    val shape = if (c.shape == SchemeShape.SIEGEL) CircleShape else RectangleShape
    val edge = when (c.shape) {
        SchemeShape.KOHLE -> c.muted
        SchemeShape.VERLIES -> c.frame
        else -> c.border
    }
    val fill = when {
        checked -> c.green
        c.shape == SchemeShape.KOHLE -> Color.Black
        c.shape == SchemeShape.VERLIES -> Color.Transparent
        else -> c.panelLight
    }
    Box(
        Modifier.size(16.dp).background(fill, shape).border(if (c.shape == SchemeShape.KOHLE) 1.dp else 2.dp, edge, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) Text("✓", color = c.ink, fontSize = 11.sp, fontWeight = FontWeight.Black)
    }
}

/** The stripe at the left edge like the game's cards: red striped = overdue, gold = due today. */
private fun Modifier.stripe(stripe: RowStripe): Modifier = if (stripe == RowStripe.NONE) this else drawBehind {
    val width = 4.dp.toPx()
    val step = 4.dp.toPx()
    if (stripe == RowStripe.DUE) {
        drawRect(GOLD, size = Size(width, size.height))
        return@drawBehind
    }
    var y = 0f
    var red = true
    while (y < size.height) {
        drawRect(if (red) RED else DARK, Offset(0f, y), Size(width, minOf(step, size.height - y)))
        y += step
        red = !red
    }
}

// The stripes in the game's own colors in every scheme, like its quest cards.
private val RED = Color(0xFFE2492F)
private val GOLD = Color(0xFFF5C542)
private val DARK = Color(0xFF0E1024)

/** "All done": the same numbers as the notification, a pixel hero, a little confetti. No saying. */
@Composable
private fun ColumnScope.Celebration(done: DayDone, onOpen: (String) -> Unit, onClose: () -> Unit) {
    val c = Kwesto.colors
    // Like the list: the numbers scroll in landscape, the buttons stay in place.
    Column(
        Modifier.weight(1f, fill = false).fillMaxWidth().confetti(listOf(c.gold, c.green, c.red))
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            stringResource(R.string.now_all_done).uppercase(), style = MaterialTheme.typography.titleLarge,
            color = c.gold, fontWeight = FontWeight.Bold,
        )
        Hero(Modifier.width(56.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile("${done.quests}/${done.of}", stringResource(R.string.now_tile_quests), c.gold)
            Tile("${done.taps}×", stringResource(R.string.now_tile_taps), c.green)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile("${done.streak}", stringResource(R.string.now_tile_streak), c.gold)
            if (done.bossHpMax > 0) {
                Tile(
                    "${done.bossHp}/${done.bossHpMax}",
                    stringResource(if (done.perfect) R.string.now_tile_boss_safe else R.string.now_tile_boss),
                    if (done.perfect) c.green else c.red,
                )
            }
        }
        Column(
            Modifier.fillMaxWidth().pixelFrame(c).padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                stringResource(R.string.remind_sticky_earned, done.xp, done.gold),
                style = MaterialTheme.typography.titleMedium, color = c.gold, fontWeight = FontWeight.Bold,
            )
            Text(stringResource(R.string.now_earned), style = MaterialTheme.typography.labelMedium, color = c.text)
        }
    }
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Closed already (in the game): nothing left to do but close the window.
        if (!done.closed) PixelButton(stringResource(R.string.now_close_day), { onOpen("close") }, Modifier.fillMaxWidth())
        PixelLink(stringResource(R.string.now_close), onClose)
    }
}

@Composable
private fun RowScope.Tile(value: String, label: String, color: Color) {
    val c = Kwesto.colors
    Column(
        Modifier.weight(1f).pixelFrame(c).padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, style = MaterialTheme.typography.titleLarge, color = color, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelSmall, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Pixel confetti behind the celebration: small squares at fixed places (the same every time, no chance). */
private fun Modifier.confetti(colors: List<Color>): Modifier = drawBehind {
    val dot = 4.dp.toPx()
    for (i in 0 until 24) {
        val x = (i * 37 % 100) / 100f * size.width
        val y = (i * 53 % 100) / 100f * size.height
        drawRect(colors[i % colors.size].copy(alpha = 0.55f), Offset(x, y), Size(dot, dot))
    }
}

@Composable
private fun clock(time: Long): String = DateFormat.getTimeFormat(LocalContext.current).format(Date(time))
