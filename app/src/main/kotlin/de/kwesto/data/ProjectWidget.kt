package de.kwesto.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * The home screen widget "Project" (widget/ProjectWidget.kt): one project's wall as on the quest page (siege.js on the
 * server). Its values are the server's `projects` (asked with ?projects=1 only while such a widget is placed, server
 * 0.15+). Here is only what the picture shows and where; how a plan is worked out, only the server knows.
 */

/** One check of the timeline: a milestone or the deadline. By [day], [need] tasks should be done. */
data class ProjectCheck(val day: String, val open: Boolean, val need: Int)

/** [asked]: so many tasks should be done by now. [behindDays]: null while the project is on track. [working]: the task in progress. */
data class ProjectItem(
    val id: Long, val title: String, val done: Int, val total: Int, val start: String?, val deadline: String?,
    val onPlan: Boolean?, val behindDays: Int, val asked: Int, val checks: List<ProjectCheck>, val working: String?,
)

private fun JSONObject.text(key: String): String? = if (isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }

/** Null: an older server, or not asked for. */
internal fun parseProjects(list: JSONArray?): List<ProjectItem>? = list?.let {
    (0 until it.length()).mapNotNull { i ->
        val p = it.optJSONObject(i) ?: return@mapNotNull null
        val checks = p.optJSONArray("checks") ?: JSONArray()
        ProjectItem(
            id = p.optLong("id"), title = p.optString("title"), done = p.optInt("done", 0), total = p.optInt("total", 0),
            start = p.text("start"), deadline = p.text("deadline"),
            onPlan = p.text("plan")?.let { plan -> plan != "behind" }, behindDays = p.optInt("behind_days", 0), asked = p.optInt("asked", 0),
            checks = (0 until checks.length()).mapNotNull { k ->
                checks.optJSONObject(k)?.let { c -> ProjectCheck(c.optString("day"), c.optString("result") == "open", c.optInt("need", 0)) }
            },
            working = p.optJSONObject("working")?.text("title"),
        )
    }
}

/**
 * A project on the game day [today]. [daysLeft]: below 0 past the deadline, null without one. [onPlan] is only known on the
 * day the server said it, and never past the deadline ("3 days over" says it): else null.
 */
data class ProjectShown(val item: ProjectItem, val daysLeft: Int?, val onPlan: Boolean?, val today: LocalDate?)

fun projectShown(item: ProjectItem, clock: DayClock?, now: Long): ProjectShown {
    val today = gameDayAt(clock, now) ?: clock?.day
    val day = dateOf(today)
    val left = dateOf(item.deadline)?.let { end -> day?.let { ChronoUnit.DAYS.between(it, end).toInt() } }
    return ProjectShown(item, left, item.onPlan.takeIf { today == clock?.day && (left == null || left >= 0) }, day)
}

private fun dateOf(day: String?): LocalDate? = runCatching { LocalDate.parse(day) }.getOrNull()

/** How a brick looks: cleared (only its green floor is left), missing (the time so far asks for it already) or standing. */
enum class Brick { CLEARED, MISSING, STANDING }

/** A stretch of the wall, [from] to [to] in pixels from its left edge. */
data class WallPart(val from: Int, val to: Int, val brick: Brick)

/** One block per check, [from] to [to]; [next]: the first one still open, it gets a frame. */
data class WallBlock(val from: Int, val to: Int, val next: Boolean, val parts: List<WallPart>)

/** [arrow]: where today is, in pixels from the left. */
data class Wall(val blocks: List<WallBlock>, val arrow: Int)

/** From this many tasks on the bricks stand without gaps, from the second on they melt into stretches (as on the page). */
const val BRICKS_JOINED = 25
const val BRICKS_MELTED = 60

/** How many tasks belong to each check: up to its goal, never fewer than the one before, the last takes the rest. */
internal fun wallParts(checks: List<ProjectCheck>, total: Int): List<IntRange> {
    var before = 0
    return checks.mapIndexed { i, c ->
        val upTo = if (i == checks.lastIndex) total else minOf(total, maxOf(before, c.need))
        (before until upTo).also { before = upTo }
    }
}

/**
 * The wall on [width] pixels; [dp] = pixels per dp. Every block is equally wide, whatever its days. Null without a
 * deadline or tasks: then a plain bar stands there.
 */
fun wallOf(shown: ProjectShown, width: Int, dp: Float): Wall? {
    val p = shown.item
    if (p.checks.isEmpty() || p.total <= 0 || width <= 0) return null
    val n = p.checks.size
    // Many checks on a small widget: the gaps shrink before the blocks do.
    val gap = minOf(4 * dp, width / (n * 4f))
    val pad = minOf(3 * dp, width / (n * 8f))
    val wide = (width - gap * (n - 1)) / n
    val next = p.checks.indexOfFirst { it.open }
    fun brick(i: Int) = if (i < p.done) Brick.CLEARED else if (i < p.asked) Brick.MISSING else Brick.STANDING
    val blocks = wallParts(p.checks, p.total).mapIndexed { k, tasks ->
        val left = k * (wide + gap)
        val from = left + pad
        val room = wide - 2 * pad
        val count = tasks.count()
        val seam = if (p.total > BRICKS_JOINED) 0f else minOf(2 * dp, room / (count * 3f))
        val one = (room - seam * (count - 1)) / count
        var parts = tasks.mapIndexed { j, i ->
            val x = from + j * (one + seam)
            WallPart(x.toInt(), maxOf(x.toInt() + 1, (x + one).toInt()), brick(i))
        }
        if (p.total > BRICKS_MELTED) parts = parts.groupBy { it.brick }.map { (look, all) -> WallPart(all.first().from, all.last().to, look) }
        WallBlock(left.toInt(), (left + wide).toInt(), k == next, parts)
    }
    return Wall(blocks, (width * todayShare(shown, next)).toInt())
}

/** Where today is on the wall, 0 to 1. */
private fun todayShare(shown: ProjectShown, next: Int): Float {
    if (next < 0) return 1f
    val checks = shown.item.checks
    val from = dateOf(if (next > 0) checks[next - 1].day else shown.item.start)
    val to = dateOf(checks[next].day)
    val share = if (from == null || to == null || shown.today == null) 0f
        else (ChronoUnit.DAYS.between(from, shown.today).toFloat() / maxOf(1L, ChronoUnit.DAYS.between(from, to))).coerceIn(0f, 1f)
    return (next + share) / checks.size
}

/** Below this width (dp) only title, wall and one line. */
const val PROJECT_WIDE_MIN_WIDTH = 200
