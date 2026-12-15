package de.kwesto.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ChangelogTest {
    @Test
    fun versionFromCode() {
        assertEquals("0.1.0", versionOfCode(100))
        assertEquals("1.2.3", versionOfCode(10203))
        assertEquals("0.10.0", versionOfCode(1000))
    }

    @Test
    fun onlyNewerVersionsUpToTheRunningOneAreNews() {
        val releases = listOf(300, 200, 100).map { AppRelease(it, mapOf("en" to "v$it")) }
        assertEquals(listOf(300, 200), unseen(releases, seen = 100, current = 300).map { it.code })
        assertEquals(emptyList<Int>(), unseen(releases, seen = 300, current = 300).map { it.code })
        assertEquals(listOf(200), unseen(releases, seen = 100, current = 200).map { it.code })
    }
}
