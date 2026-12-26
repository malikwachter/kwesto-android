package de.kwesto.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JumpTest {
    @Test
    fun aBrowserSharesTitleAndLink() {
        val jump = sharedJump("Read  this\narticle", "https://example.org/a?b=1&c=2")
        assertEquals(Jump("new", "Read this article", "https://example.org/a?b=1&c=2"), jump)
        // & and = inside the text must not become new parts of the address
        assertEquals("go=new&title=Read+this+article&note=https%3A%2F%2Fexample.org%2Fa%3Fb%3D1%26c%3D2", jump!!.fragment())
    }

    @Test
    fun withoutSubjectTheFirstLineIsTheTitle() {
        assertEquals(Jump("new", "Buy milk", "and bread\nand eggs"), sharedJump(null, "  Buy milk\nand bread\nand eggs "))
        assertEquals(Jump("new", "Call back"), sharedJump("", "Call back"))
    }

    @Test
    fun aLongFirstLineStaysWholeInTheNote() {
        val long = "x".repeat(TITLE_MAX + 1)
        assertEquals(Jump("new", "", long), sharedJump(null, long))
        assertEquals(NOTE_MAX, sharedJump("Title", "y".repeat(NOTE_MAX + 50))!!.note.length)
    }

    @Test
    fun sharedToKwestoIdea() {
        assertEquals("go=idea&title=Paint+the+shed&note=in+green", sharedJump(null, "Paint the shed\nin green", go = "idea")!!.fragment())
        assertEquals("go=idea", shortcutJump("idea")!!.fragment())
        assertNull(sharedJump(null, "", go = "idea"))
    }

    @Test
    fun nothingSharedIsNoJump() {
        assertNull(sharedJump(null, null))
        assertNull(sharedJump(" ", "\n"))
    }

    @Test
    fun onlyKnownShortcuts() {
        assertEquals("go=battle", shortcutJump("battle")!!.fragment())
        assertNull(shortcutJump("shop"))
        assertEquals("go=close", shortcutJump("close", inner = true)!!.fragment())   // the celebration's "Close the day"
        assertNull(shortcutJump("close"))   // … but not from another app's intent
        assertTrue("close" !in JUMPS)   // … and never a shortcut on the app icon
        assertEquals("go=hero", shortcutJump("hero", inner = true)!!.fragment())   // the notification "new badge"
        assertNull(shortcutJump("hero"))
        assertEquals("go=shop", shortcutJump("shop", inner = true)!!.fragment())   // the notification "enough gold"
        assertNull(shortcutJump("shop"))
        assertEquals("go=encounter", shortcutJump("encounter", inner = true)!!.fragment())   // the notification "… is waiting"
        assertNull(shortcutJump("encounter"))
        assertNull(shortcutJump(null))
    }

    @Test
    fun anOlderServerGetsNoShortcuts() {
        assertEquals(emptyList<String>(), offeredJumps(emptyList()))
        assertEquals(listOf("new", "battle"), offeredJumps(listOf("battle", "new", "something-newer")))
        assertEquals(listOf("new", "idea", "today", "battle"), offeredJumps(listOf("new", "today", "battle", "idea")))   // "New idea" second
    }
}
