package de.kwesto.share

import android.content.Intent

/** Text from the page, e.g. a project's tasks, to any other app through Android's share sheet. */
object TextShare {
    /** Android hands an intent over in one piece of at most 1 MB, two bytes per character: the page cuts there too. */
    private const val MAX = 100_000

    /** [title] becomes the subject, for an app that has one (a mail). Null: nothing to share. */
    fun intent(title: String, text: String): Intent? {
        if (text.isBlank()) return null
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text.take(MAX))
        if (title.isNotBlank()) send.putExtra(Intent.EXTRA_SUBJECT, title)
        return Intent.createChooser(send, title.ifBlank { null })
    }
}
