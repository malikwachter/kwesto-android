package de.kwesto.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * The badges' wax seals, copied from the server's app/static/sprites.js (SEAL, SEAL_CROWN,
 * SEAL_RIBBONS, BADGE_TIERS, BADGE_SYMBOLS and seal() there), for the notification "new badge" and
 * the shared picture. A new badge on the server: copy its symbol here too, until then its seal has
 * no symbol (still the right color).
 *
 * A seal is a frame with a 5×5 symbol pressed into its middle (x = 4, y = 4). "1" = the wax, "2" =
 * its dark tone (shade, ribbons, symbol); both come from the tier, so one frame serves all seven colors.
 */
private val SEAL = listOf(
    "...k.kkk.k...", "..k1k111k1k..", ".k111111111k.", "k11111111112k", ".k111111112k.", "k11111111112k",
    ".k111111112k.", "k11111111112k", ".k111111112k.", "k11111111112k", ".k2k22222k2k.", "..k.kkkkk.k..",
)
private val SEAL_CROWN = listOf("....k.k.k....", "...kykykyk...", "...kyyyyyk...")   // amethyst, the last step
private val SEAL_RIBBONS = listOf("...k2k.k2k...", "..k22k.k22k..", "..k2k...k2k..", "..kk.....kk..")   // ruby and up

/** Wax and dark tone per tier (the server's game.achievement_tier): bronze, silver, gold, ruby, sapphire, amethyst, emerald. */
private val BADGE_TIERS = listOf(
    0xFFF08A3C to 0xFF5A3A24, 0xFFE8E8F0 to 0xFF9AA3B5, 0xFFF5C542 to 0xFFB8892A, 0xFFE2492F to 0xFF9C2A1A,
    0xFF4A7FB5 to 0xFF2C4F7C, 0xFFB9A3E3 to 0xFF7A5FB0, 0xFF2FBF71 to 0xFF12623A,
)

/** One symbol per badge (keys as in ACHIEVEMENTS in the server's app/items.py), "x" = pressed in. */
val BADGE_SYMBOLS: Map<String, List<String>> = mapOf(
    "bosses" to listOf(".xxx.", "xxxxx", "x.x.x", "xxxxx", ".x.x."),
    "streak" to listOf("..x..", ".xx.x", ".xxxx", "xx.xx", ".xxx."),
    "level" to listOf("..x..", "xxxxx", ".xxx.", ".x.x.", "x...x"),
    "on_time" to listOf(".xxx.", "x...x", "x.x.x", "x...x", ".xxx."),
    "on_time_row" to listOf(".xxx.", "x.x.x", "x.xxx", "x...x", ".xxx."),
    "keep_going" to listOf("x.x..", ".x.x.", "..x.x", ".x.x.", "x.x.."),
    "week_goals" to listOf(".x.x.", "xxxxx", "x...x", "x.x.x", "xxxxx"),
    "unbreakable" to listOf("xx.xx", "xxxxx", "xxxxx", ".xxx.", "..x.."),
    "companion" to listOf(".x.x.", "x...x", ".xxx.", "xxxxx", ".xxx."),
    "collector" to listOf(".xxx.", "x...x", "xx.xx", "x...x", "xxxxx"),
    "monsters" to listOf(".....", ".xxx.", "xx.xx", ".xxx.", "....."),
    "big_project" to listOf("..x..", ".x.x.", ".xxx.", "xxxxx", "xxxxx"),
    "perfect_week" to listOf("....x", "...xx", "x.xx.", "xxx..", ".x..."),
    "anniversary" to listOf("..x..", ".....", ".xxx.", ".xxx.", "xxxxx"),
    "first_pet" to listOf("..x..", ".xxx.", "xx.xx", "xxxxx", ".xxx."),
    "first_project" to listOf("xxxxx", "xxxx.", "x....", "x....", "x...."),
    "first_win" to listOf("....x", "...x.", "x.x..", ".x...", "x.x.."),
    "rewarded" to listOf(".x.x.", "xxxxx", "xx.xx", "xx.xx", "xxxxx"),
    "namer" to listOf("....x", "...xx", "..xx.", ".x...", "x...."),
    "fully_equipped" to listOf("xxxxx", "xx.xx", "x...x", ".x.x.", "..x.."),
    "xray" to listOf(".....", "xx.xx", "xxxxx", "xx.xx", "....."),
    "close_call" to listOf("xx.xx", "x.xxx", "xx.xx", ".x.x.", "..x.."),
    "saver" to listOf(".xxx.", "xx.xx", "xx.xx", "xx.xx", ".xxx."),
    "stylish" to listOf("...xx", "..xxx", ".xx..", "xx...", "x...."),
    "comeback" to listOf("..x..", ".xxx.", "x.x.x", "..x..", "..x.."),
    "bullseye" to listOf("xxxxx", "x...x", "x.x.x", "x...x", "xxxxx"),
    "undecided" to listOf(".xxx.", "x...x", "..xx.", ".....", "..x.."),
    "identity_crisis" to listOf("xxxxx", "x.x.x", "xxxxx", "xx.xx", ".xxx."),
    "regular" to listOf(".x.x.", "xxxxx", "x.x.x", "x.x.x", ".xxx."),
    "back_from_holiday" to listOf("x.x.x", ".xxx.", "xxxxx", ".xxx.", "x.x.x"),
    "final_whistle" to listOf("xxxxx", ".x.x.", "..x..", ".xxx.", "xxxxx"),
    "got_up" to listOf("..x..", ".xxx.", "..x..", ".x.x.", "x...x"),
    "lucky_day" to listOf(".x.x.", "xx.xx", "..x..", "xx.xx", ".x.x."),        // clover
    "weekend_warrior" to listOf("x...x", ".x.x.", "..x..", ".x.x.", "x...x"),
    "pet_birthday" to listOf("..x..", "..x..", "xxxxx", "x...x", "xxxxx"),
    "archivist" to listOf("xx.xx", "x.x.x", "x.x.x", "xxxxx", "....."),
    "travellers" to listOf("xxxx.", "xxxxx", "xxxx.", "..x..", "..x.."),       // signpost
    "wheel_of_year" to listOf(".xxx.", "x.x.x", "xxxxx", "x.x.x", ".xxx."),    // wheel with spokes
    "good_intentions" to listOf("xxxx.", "x..x.", "x.xx.", "x..x.", ".xxxx"),  // scroll
)

/** The tier as a number the seal knows: anything else (a newer server's tier) becomes bronze, like sprites.js. */
private fun knownTier(tier: Int) = if (tier in BADGE_TIERS.indices) tier else 0

/** The seal's pixel rows: as big as needed (crown on top for amethyst, ribbons below from ruby to amethyst). */
fun sealRows(key: String, tier: Int): List<String> {
    val t = knownTier(tier)
    val grid = SEAL.map { it.toCharArray() }
    BADGE_SYMBOLS[key]?.forEachIndexed { y, row ->
        row.forEachIndexed { x, c -> if (c == 'x') grid[4 + y][4 + x] = '2' }
    }
    val fancy = t in 3..5   // ruby and up: ribbons and a white shine, to be told apart in four tones too
    if (fancy) {
        grid[2][3] = 'w'
        grid[3][2] = 'w'
    }
    return (if (t == 5) SEAL_CROWN else emptyList()) + grid.map { String(it) } + (if (fancy) SEAL_RIBBONS else emptyList())
}

/** The colors of a seal: the sprites' own, plus "1" and "2" from its tier. */
fun sealColors(tier: Int): Map<Char, Color> {
    val (wax, shade) = BADGE_TIERS[knownTier(tier)]
    return SPRITE_COLORS + mapOf('1' to Color(wax), '2' to Color(shade))
}
