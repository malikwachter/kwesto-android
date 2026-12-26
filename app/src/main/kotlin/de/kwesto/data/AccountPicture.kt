package de.kwesto.data

import java.util.Locale

/** An account picture has 7 × 7 blocks. */
const val PICTURE_SIZE = 7

/** Which of the scheme's colors a picture has. In this order: the game counts them the same way. */
enum class PictureColor { GOLD, GREEN, RED, BLUE }

/** [blocks]: x and y of the left half and the middle column, the right half mirrors them. */
data class AccountPicture(val color: PictureColor, val blocks: List<Pair<Int, Int>>)

/**
 * The game's picture of an account, made from its name (the server's account.js, identiconPattern): the same
 * name gives the same picture in the page and in the app. So this must count exactly like the page does.
 */
fun accountPicture(name: String): AccountPicture {
    val next = seededNumbers("H2" + name.lowercase(Locale.ROOT))
    val color = PictureColor.entries[(next() * PictureColor.entries.size).toInt()]
    val half = (PICTURE_SIZE + 1) / 2
    val all = PICTURE_SIZE * half
    while (true) {   // too empty, too full or nothing in the last row: rolled again
        val blocks = buildList {
            for (y in 0 until PICTURE_SIZE) for (x in 0 until half) if (next() < 0.5) add(x to y)
        }
        if (blocks.size >= all * 0.38 && blocks.size <= all * 0.8 && blocks.any { it.second == PICTURE_SIZE - 1 }) return AccountPicture(color, blocks)
    }
}

/** JavaScript's Math.imul and >>> are Kotlin's Int times and ushr. */
private fun seededNumbers(text: String): () -> Double {
    var state = 2166136261L.toInt()
    text.codePoints().forEach { state = (state xor it) * 16777619 }
    return {
        state += 0x6D2B79F5
        var n = (state xor (state ushr 15)) * (1 or state)
        n = (n + (n xor (n ushr 7)) * (61 or n)) xor n
        (n xor (n ushr 14)).toUInt().toDouble() / 4294967296.0
    }
}
