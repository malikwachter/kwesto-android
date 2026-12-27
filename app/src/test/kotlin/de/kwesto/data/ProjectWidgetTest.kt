package de.kwesto.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectWidgetTest {
    private val hour = 3_600_000L

    private fun answer(done: Int = 8, asked: Int = 7, total: Int = 14, plan: String = "\"ok\"", deadline: String = "\"2027-01-05\"") = """
        {"reminders": [], "today": {"day": "2026-12-26", "until": 7200}, "projects": [{"id": 4, "title": "Move house", "done": $done,
         "total": $total, "start": "2026-12-01", "deadline": $deadline, "days_left": 10, "plan": $plan, "behind_days": 2, "asked": $asked,
         "checks": [{"day": "2026-12-20", "result": "met", "need": 5}, {"day": "2026-12-30", "result": "open", "need": 10},
                    {"day": "2027-01-05", "result": "open", "need": 14}], "working": {"id": 9, "title": "Pack"}}]}"""

    private fun shown(text: String, now: Long = 0): ProjectShown =
        projectShown(parseReminders(text, 0)!!.projects!!.single(), dayClock(text, 0), now)

    @Test
    fun readsTheServersProjects() {
        val p = shown(answer())
        assertEquals("Move house", p.item.title)
        assertEquals("Pack", p.item.working)
        assertEquals(10, p.daysLeft)
        assertEquals(true, p.onPlan)
        assertEquals(false, shown(answer(plan = "\"behind\"")).onPlan)
        assertEquals(true, shown(answer(plan = "\"ahead\"")).onPlan)
        assertNull(parseReminders("""{"reminders": []}""", 0)!!.projects)   // an older server
        assertEquals(emptyList<ProjectItem>(), parseReminders("""{"reminders": [], "projects": []}""", 0)!!.projects)
        assertEquals(2 * hour, parseReminders(answer(), 0)!!.dayChangeWake)
    }

    private fun series(vararg parts: Pair<Int, String>) = parseReminders(
        """{"reminders": [], "projects": [${parts.joinToString { """{"id": ${it.first}, "title": "Part"${it.second}}""" }}]}""", 0)!!.projects!!

    /** Finished: the widget goes on with the part after it, also over two finished at once. */
    @Test
    fun theWidgetFollowsItsSeries() {
        val open = series(4 to """, "follows": []""", 7 to """, "follows": []""")
        assertEquals(4L, projectOf(open, listOf(4))?.id)
        assertEquals(9L, projectOf(series(7 to """, "follows": []""", 9 to """, "follows": [4]"""), listOf(4))?.id)
        assertEquals(12L, projectOf(series(12 to """, "follows": [9, 4]"""), listOf(4))?.id)
        assertNull(projectOf(series(7 to """, "follows": []"""), listOf(4)))   // finished, nothing follows (yet)
        assertNull(projectOf(series(7 to ""), listOf(4)))   // an older server doesn't say
        assertNull(projectOf(open, emptyList()))   // nothing chosen: never just any project
    }

    /** It moved on from 4 to 9 and remembers both. */
    @Test
    fun theTrailHelpsWhenAPartIsUntickedOrDeleted() {
        val trail = trailFromText(trailToText(listOf(4L, 9L)))
        assertEquals(listOf(4L, 9L), trail)
        assertEquals(4L, projectOf(series(4 to """, "follows": []""", 9 to """, "follows": []"""), trail)?.id)   // 4 is open again
        assertEquals(9L, projectOf(series(9 to """, "follows": []"""), trail)?.id)   // 4 was deleted
        assertEquals(12L, projectOf(series(12 to """, "follows": [9]"""), trail)?.id)
        assertEquals(listOf(4L), trailFromText("4"))   // chosen with app 0.9
        assertEquals(emptyList<Long>(), trailFromText(null))
    }

    /** One day less at once, but whether it is still on track only the server knows. */
    @Test
    fun offlineAfterTheDayChange() {
        val p = shown(answer(), now = 3 * hour)
        assertEquals(9, p.daysLeft)
        assertNull(p.onPlan)
        assertEquals(-1, shown(answer(deadline = "\"2026-12-25\"")).daysLeft)
        assertNull(shown(answer(deadline = "\"2026-12-25\"")).onPlan)
    }

    @Test
    fun theWallAsOnThePage() {
        val wall = wallOf(shown(answer(done = 6, asked = 8)), 300, 1f)!!
        assertEquals(listOf(5, 5, 4), wall.blocks.map { it.parts.size })
        assertEquals(listOf(false, true, false), wall.blocks.map { it.next })
        assertEquals(
            List(6) { Brick.CLEARED } + List(2) { Brick.MISSING } + List(6) { Brick.STANDING },
            wall.blocks.flatMap { it.parts }.map { it.brick },
        )
        assertEquals(160, wall.arrow)   // the second of three parts, 6 of its 10 days are over
        assertTrue(wall.blocks.last().to <= 300)
    }

    @Test
    fun manyTasksMeltButStayInTheirBlocks() {
        val wall = wallOf(shown(answer(done = 30, asked = 50, total = 90)), 300, 1f)!!
        assertEquals(listOf(Brick.CLEARED, Brick.MISSING, Brick.STANDING), wall.blocks.last().parts.map { it.brick })
        wall.blocks.forEach { block -> assertTrue(block.parts.all { it.from >= block.from && it.to <= block.to }) }
    }

    /** Goals that go down again or beyond the tasks there are, blocks without tasks, a tiny widget. */
    @Test
    fun oddTimelinesDrawToo() {
        val checks = listOf(8, 5, 99, 3).map { ProjectCheck("2026-12-30", true, it) }
        assertEquals(listOf(8, 0, 2, 0), wallParts(checks, 10).map { it.count() })
        val item = shown(answer()).item
        val many = item.copy(checks = List(40) { ProjectCheck("nonsense", true, it) }, total = 40, start = null)
        assertNotNull(wallOf(projectShown(many, null, 0), 60, 1f))
        assertNull(wallOf(projectShown(item.copy(checks = emptyList()), null, 0), 300, 1f))   // no deadline: a plain bar
        assertNull(wallOf(projectShown(item.copy(total = 0), null, 0), 300, 1f))
    }

    private fun missed(need: Int, missing: Int) = ProjectCheck("2026-12-10", false, need, missed = true, missing = missing)
    private fun open(day: String, need: Int) = ProjectCheck(day, true, need)

    /** The page's examples (siegeParts in siege.js), so both draw the same wall. */
    @Test
    fun missedTasksDueLaterMoveThere() {
        val later = listOf(open("2026-12-30", 2), open("2027-01-05", 4), open("2027-01-10", 6))
        assertEquals(listOf(0, 2, 2, 2), wallParts(listOf(missed(2, 2)) + later, 6).map { it.count() })
        assertEquals(listOf(1, 0, 1, 2, 2), wallParts(listOf(missed(2, 1), missed(4, 4)) + later, 6).map { it.count() })
        // The deadline stayed: the missed tasks stay where they were.
        assertEquals(listOf(2, 2), wallParts(listOf(missed(2, 2), open("2026-12-30", 4)), 4).map { it.count() })
        // A server that doesn't say how many: as before, without a crash.
        assertEquals(listOf(2, 0, 2, 2), wallParts(listOf(missed(2, 0)) + later, 6).map { it.count() })
    }

    @Test
    fun aMissedCheckWithoutTasksIsAThinPost() {
        val item = shown(answer()).item.copy(
            done = 0, total = 6, checks = listOf(ProjectCheck("2026-12-22", false, 2, missed = true, missing = 2), open("2026-12-30", 2), open("2027-01-05", 4), open("2027-01-10", 6)),
        )
        val wall = wallOf(projectShown(item, DayClock("2026-12-26", 1), 0), 300, 1f)!!
        assertEquals(listOf(true, false, false, false), wall.blocks.map { it.post })
        assertEquals(6, wall.blocks[0].to - wall.blocks[0].from)
        assertEquals(10, wall.blocks[1].from)
        assertEquals(300, wall.blocks.last().to)
        assertEquals(1, wall.blocks.drop(1).map { (it.to - it.from + 1) / 2 }.distinct().size)   // equally wide, up to rounding
        assertEquals(58, wall.arrow)   // past the post, half of the first of three blocks
    }

    @Test
    fun readsWhatAMissedCheckLacked() {
        val text = answer().replace("\"result\": \"met\", \"need\": 5", "\"result\": \"missed\", \"need\": 5, \"missing\": 3")
        assertEquals(ProjectCheck("2026-12-20", false, 5, missed = true, missing = 3), shown(text).item.checks.first())
    }

    @Test
    fun pastTheLastCheckTheArrowIsAtTheEnd() {
        val item = shown(answer()).item
        val over = item.copy(checks = item.checks.map { it.copy(open = false) })
        assertEquals(300, wallOf(projectShown(over, null, 0), 300, 1f)!!.arrow)
    }
}
