package de.kwesto.data

import org.json.JSONObject

/**
 * The random encounter waiting for an answer: `encounter` in `GET /api/widget`, servers from 0.10 on,
 * null when nobody waits. It is answered only in the page (`/#go=encounter`); the app tells once that
 * someone is there (a notification, reminders/Notifications.kt encounter). [key] names it (the app has
 * the names, an unknown key gets a plain "someone is waiting"), [kind] is its sort (help, pet, trade,
 * task, bonus, challenge), [until] the phone's time after which it moves on unanswered.
 */
data class Encounter(val id: Long, val key: String, val kind: String, val until: Long?)

/** Missing or odd: none, so nothing is ever announced from a broken answer. [receivedAt]: the phone's clock. */
internal fun parseEncounter(json: JSONObject?, receivedAt: Long): Encounter? {
    if (json == null || !json.has("id") || !json.has("key")) return null
    val until = if (json.has("until") && !json.isNull("until")) receivedAt + json.getLong("until") * 1000 else null
    return Encounter(json.getLong("id"), json.getString("key"), json.optString("kind"), until)
}

/**
 * What to do with the encounter in a fresh answer. [notified]: the encounter the app last told about
 * (kept). A new one is told once (it replaces an older notification). Once it is answered or has moved
 * on, its notification goes ([EncounterStep.remove]), so it never points at someone who left.
 */
data class EncounterStep(val show: Boolean, val remove: Boolean, val keep: Long?)

fun encounterStep(encounter: Encounter?, notified: Long?): EncounterStep = when {
    encounter == null -> EncounterStep(show = false, remove = notified != null, keep = null)
    notified == encounter.id -> EncounterStep(show = false, remove = false, keep = notified)
    else -> EncounterStep(show = true, remove = false, keep = encounter.id)
}
