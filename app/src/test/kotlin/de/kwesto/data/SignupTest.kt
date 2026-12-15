package de.kwesto.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SignupTest {
    @Test
    fun goodValues() = assertNull(checkSignup(" Hero_1.a-b ", "secret123", "secret123"))

    @Test
    fun nameRulesLikeTheServer() {
        assertEquals(SignupProblem.NAME_EMPTY, checkSignup("  ", "secret123", "secret123"))
        assertEquals(SignupProblem.NAME_INVALID, checkSignup("Jö", "secret123", "secret123"))
        assertEquals(SignupProblem.NAME_INVALID, checkSignup("two words", "secret123", "secret123"))
        assertEquals(SignupProblem.NAME_INVALID, checkSignup("x".repeat(31), "secret123", "secret123"))
        // A Cyrillic "а" looks like "a": the server refuses it, so does the app.
        assertEquals(SignupProblem.NAME_INVALID, checkSignup("аdmin", "secret123", "secret123"))
    }

    @Test
    fun passwordRules() {
        assertEquals(SignupProblem.PASSWORD_SHORT, checkSignup("hero", "1234567", "1234567"))
        assertEquals(SignupProblem.PASSWORD_LONG, checkSignup("hero", "x".repeat(257), "x".repeat(257)))
        assertEquals(SignupProblem.PASSWORDS_DIFFER, checkSignup("hero", "secret123", "secret124"))
    }
}
