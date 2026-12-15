package de.kwesto.data

/**
 * The server's rules for a new account (accounts.py: NAME_PATTERN, PASSWORD_MIN, PASSWORD_MAX).
 * The app checks them before sending, so a typo shows at once; the server checks again anyway.
 */
const val NAME_MAX = 30
const val PASSWORD_MIN = 8
const val PASSWORD_MAX = 256
private val NAME_PATTERN = Regex("[A-Za-z0-9_.-]{1,$NAME_MAX}")

enum class SignupProblem { NAME_EMPTY, NAME_INVALID, PASSWORD_SHORT, PASSWORD_LONG, PASSWORDS_DIFFER }

/** The first problem with these values, or null if the server should take them. */
fun checkSignup(name: String, password: String, repeat: String): SignupProblem? = when {
    name.isBlank() -> SignupProblem.NAME_EMPTY
    !NAME_PATTERN.matches(name.trim()) -> SignupProblem.NAME_INVALID
    password.length < PASSWORD_MIN -> SignupProblem.PASSWORD_SHORT
    password.length > PASSWORD_MAX -> SignupProblem.PASSWORD_LONG
    password != repeat -> SignupProblem.PASSWORDS_DIFFER
    else -> null
}
