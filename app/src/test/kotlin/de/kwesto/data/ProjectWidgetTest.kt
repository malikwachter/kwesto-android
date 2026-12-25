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

    @Test
    fun pastTheLastCheckTheArrowIsAtTheEnd() {
        val item = shown(answer()).item
        val over = item.copy(checks = item.checks.map { it.copy(open = false) })
        assertEquals(300, wallOf(projectShown(over, null, 0), 300, 1f)!!.arrow)
    }
}
