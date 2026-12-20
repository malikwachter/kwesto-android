package de.kwesto.data

/**
 * Is today a pause day? For the bar above the game (ui/web/PauseBar.kt) and the hero widget's tag
 * (drafts P1 and H1, planung/features/pausentag-entwuerfe.html, Nudel 2026-12-20). The server says it
 * as `paused` in /api/widget (always sent, servers from 0.10 on); older answers only in the parts that
 * were asked for (`sticky`, `home`, `boss`). Only for the game day the answer was about: after the
 * day change it is a new day the app knows nothing of yet, so no pause.
 */
fun pausedNow(kept: KeptReminders, now: Long): Boolean {
    if (kept.answer?.paused != true) return false
    val clock = dayClock(kept.text, kept.receivedAt) ?: return true   // no day known: as the answer says
    return gameDayAt(clock, now) == clock.day
}

/** When [pausedNow] may change by itself: the end of the answer's game day. Null: not known. */
fun pauseEnds(kept: KeptReminders): Long? = dayClock(kept.text, kept.receivedAt)?.until
