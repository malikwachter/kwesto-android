package de.kwesto.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EncounterTest {
    private fun answer(encounter: String?) =
        parseReminders("""{"reminders": [], ${if (encounter == null) "" else "\"encounter\": $encounter"}}""", receivedAt = 1000)!!

    @Test
    fun readsTheServersEncounter() {
        val encounter = answer("""{"id": 7, "key": "robber", "kind": "challenge", "until": 3600}""").encounter
        assertEquals(Encounter(7, "robber", "challenge", 1000 + 3_600_000), encounter)
    }

    @Test
    fun noneOrAnOlderServerOrAnOddOne() {
        assertNull(answer("null").encounter)
        assertNull(answer(null).encounter)   // before 0.10: no field at all
        assertNull(answer("""{"key": "fairy"}""").encounter)   // no id
    }

    private val robber = Encounter(7, "robber", "challenge", null)

    @Test
    fun toldOnceThenRemovedWhenGone() {
        assertEquals(EncounterStep(show = true, remove = false, keep = 7), encounterStep(robber, null))
        assertEquals(EncounterStep(show = false, remove = false, keep = 7), encounterStep(robber, 7))   // told already
        assertEquals(EncounterStep(show = false, remove = true, keep = null), encounterStep(null, 7))   // answered or moved on
        assertEquals(EncounterStep(show = false, remove = false, keep = null), encounterStep(null, null))
    }

    @Test
    fun aNewOneIsToldAgain() {
        assertEquals(EncounterStep(show = true, remove = false, keep = 8), encounterStep(robber.copy(id = 8, key = "fairy"), 7))
    }
}
