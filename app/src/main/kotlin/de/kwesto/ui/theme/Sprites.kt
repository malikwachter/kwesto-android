package de.kwesto.ui.theme

import androidx.compose.ui.graphics.Color
import kotlin.math.roundToInt

/**
 * Pixel pictures as text, copied from the server's app/static/sprites.js (COLORS and SPRITES there, server v0.14):
 * every letter is one pixel, "." stays empty. Only the ones the app draws itself. The pets and the bosses are in
 * Creatures.kt, the encounters in GameSprites.kt.
 */
val SPRITE_COLORS = mapOf(
    'k' to Color(0xFF0E1024), 'w' to Color(0xFFE8E8F0), 'g' to Color(0xFF2FBF71), 'G' to Color(0xFF1E8A50),
    'y' to Color(0xFFF5C542), 'Y' to Color(0xFFB8892A), 'r' to Color(0xFFE2492F), 'R' to Color(0xFF9C2A1A),
    'b' to Color(0xFF4A7FB5), 'B' to Color(0xFF2C4F7C), 's' to Color(0xFFF2C29B), 'n' to Color(0xFF8A5A3B),
    'N' to Color(0xFF5A3A24), 'p' to Color(0xFFB9A3E3), 'P' to Color(0xFF7A5FB0), 'o' to Color(0xFFF08A3C),
    'a' to Color(0xFF9AA3B5), 'A' to Color(0xFF5D6478),
)

private fun hex(text: String) = Color(0xFF000000 or text.drop(1).toLong(16))

/** A color at 55 %: the edge of the part it belongs to (edgeTone in sprites.js). No picture has a black frame. */
private fun edgeTone(c: Color): Color {
    fun one(v: Float) = ((v * 255).roundToInt() * 0.55).roundToInt()
    return Color(one(c.red), one(c.green), one(c.blue))
}

/** "o: #f08a3c, 1: o": a letter's color, or the letter of the part whose edge it is (withEdges in sprites.js). */
internal fun letterColors(text: String): Map<Char, Color> {
    val parts = text.split(", ").filter { it.isNotEmpty() }.associate { it[0] to it.drop(3) }
    fun part(letter: Char) = parts[letter]?.let(::hex) ?: SPRITE_COLORS.getValue(letter)
    return parts.mapValues { (_, value) -> if (value.length == 1) edgeTone(part(value[0])) else hex(value) }
}

/** Every pixel of a coarser picture as four: so it is as big as the others beside it. */
internal fun List<String>.doubled(): List<String> =
    flatMap { row -> row.map { "$it$it" }.joinToString("").let { listOf(it, it) } }

/** The paw in its own size: on the quest the pet wishes for, and in its thoughts. */
val PAW = listOf(
    "...oo..oo...", "..ooo..ooo..", "..ooo..ooo..", "oo.o....o.oo", "ooo.oooo.ooo",
    ".oooooooooo.", "..oooooooo..", ".oooooooooo.", ".oooooooooo.", "..ooo..ooo..",
)

val SPRITES = mapOf(
    // 20 × 23, its letters are body parts (HERO_COLORS), not colors: later hair, skin and gear can change.
    "hero" to listOf(
        "......iiiiiiii......", ".....ihhhhhhhhi.....", "....ihhhhhhhhhhi....", "....ihHhhhhhhHhi....",
        "....ihkksssskkhi....", "....tskwsssskwst....", "....uSssssssssSu....", "....tsssskksssst....",
        ".....uSssssssSu.....", "......ukSSSSku......", ".....dkcccccckd.....", "....dccccccccccd....",
        "....dcCccccccCcd....", "...dckcccccccckcd...", "...dckCccccccCkcd...", "...dckCCCCCCCCkcd...",
        "...tsknnnnnnnnkst...", "...ttdccccccccdtt...", "......DCCCCCCD......", "......lLLkkLLl......",
        "......lLLkkLLl......", ".....fFFFkkFFFf.....", ".....ffffffffff.....",
    ),
    "egg" to listOf(
        ".....444444.....", "....4wwwwww4....", "...4wwwwwwww4...", "..4wwwwwwwwww4..", "..4wggwwwwggw4..", ".4wwggwwwwggww4.",
        ".4wwwwwwwwwwww4.", "4wwwwwwwwwwwwww4", "4wwwwwggggwwwww4", "4wwwwwggggwwwww4", "4wggwwwwwwwwggw4", "4wggwwwwwwwwggw4",
        "3WwwwwwwwwwwwwW3", ".3WWwwwwwwwwWW3.", "..3WWWWWWWWWW3..", "...3333333333...",
    ),
    "bowl" to listOf(   // the pet's food
        ".....3313.....", "...31nnon13...", "..3nonnnnon3..", ".3nnnnonnnnn3.", ".5llllllllll5.", ".4rrwrrrrwrr4.",
        ".4rrwwwwwwrr4.", "4rrrwrrrrwrrr4", "2RRRRRRRRRRRR2", ".222222222222.",
    ),
    "paw" to PAW.doubled(),   // no pet yet
)

/** What the egg, the bowl and the encounters without people bring along (EGG_COLORS, ITEM_COLORS, EDGE_COLORS in sprites.js). */
private val EGG_COLORS = letterColors("g: #4cc46a, W: #cfc0b4, w: #f6efe4, 1: k, 2: g, 3: W, 4: w")
private val HAMMER_COLORS =
    letterColors("A: #6d758a, a: #a4adbf, N: #6b452a, n: #a06c45, w: #f4f4f8, Y: #c08e2a, 1: N, 2: A, 3: n, 4: a, 5: Y, 6: w, 7: y")
private val BOWL_COLORS = letterColors("l: #f58a72, n: #b8814f, o: #8a5a34, R: #a8321f, w: #f4f4f8, 1: o, 2: R, 3: n, 4: r, 5: l")
private val EDGE_COLORS = letterColors("0: r, 1: G, 2: g, 3: b, 4: N, 5: A, 6: n, 7: a, 8: Y, 9: p, v: y, x: s, z: w")

/** The pet's blanket: 5 the cloth, 6 its shade, 7 its edge, 8 its stripe (SPRITE_COLORS.bed in sprites.js). */
private val BLANKET_COLORS = letterColors("5: #c2473d, 6: #93302f, 7: #571d20, 8: #f5c542")

/**
 * Rest time (shield) and boost time (bolt), 7 × 7, from the server's sprites.js (phase_rest, phase_boost).
 * One letter like there: on the hero widget's chip they are drawn in one color, the text color on jade or
 * gold (widget/HeroWidget.kt).
 */
val PHASE_SPRITES = mapOf(
    "phase_rest" to listOf("xxxxxxx", "xxxxxxx", "xxxxxxx", "xxxxxxx", ".xxxxx.", "..xxx..", "...x..."),
    "phase_boost" to listOf("....xx.", "...xx..", "..xx...", ".xxxxx.", "...xx..", "..xx...", ".xx...."),
)

/**
 * The hero's own letters (HERO_COLORS in sprites.js), over the usual ones: s skin, S skin shadow,
 * h hair, H hair shadow, c clothes, C clothes shadow, L legs, F shoes; their edges t, u, i, I, d, D, l, f.
 */
val HERO_COLORS = mapOf(
    's' to Color(0xFFF2C29B), 'S' to Color(0xFFD9A07A), 't' to Color(0xFF856B55), 'u' to Color(0xFF775843),
    'h' to Color(0xFF8A5A3B), 'H' to Color(0xFF5A3A24), 'i' to Color(0xFF4C3220), 'I' to Color(0xFF322014),
    'c' to Color(0xFF4A7FB5), 'C' to Color(0xFF2C4F7C), 'd' to Color(0xFF294664), 'D' to Color(0xFF182B44),
    'L' to Color(0xFF5A3A24), 'l' to Color(0xFF322014), 'F' to Color(0xFF3B2A22), 'f' to Color(0xFF201713),
)

/** The colors one picture uses: its own letters over the usual ones, if it has any (SPRITE_COLORS in sprites.js). */
fun spritePalette(name: String): Map<Char, Color> = when (name) {
    "hero" -> SPRITE_COLORS + HERO_COLORS
    "enc_friend" -> SPRITE_COLORS + HERO_COLORS + FRIEND_COLORS
    "egg" -> SPRITE_COLORS + EGG_COLORS
    "bowl" -> SPRITE_COLORS + BOWL_COLORS
    "blanket" -> BLANKET_COLORS
    "hammer" -> SPRITE_COLORS + HAMMER_COLORS
    in ENC_PEOPLE -> SPRITE_COLORS + ENC_PEOPLE_COLORS
    in GAME_SPRITES -> SPRITE_COLORS + EDGE_COLORS
    else -> SPRITE_COLORS + creatureColors(name).orEmpty()
}

/**
 * A picture's colors in a scheme: in four tones for Handheld, else its own. [dim] (a sad pet):
 * like the page's class "dim": one tone darker in four tones, else greyed out like style.css's
 * `.sad-image` (grayscale(.8) brightness(.7)). The paw for a pet to come is pale, as there.
 */
fun spriteColors(tones: List<Color>, dim: Boolean = false, name: String = ""): Map<Char, Color> {
    val palette = spritePalette(name)
    if (name == "paw") return spriteColors(tones).mapValues { (_, c) -> c.copy(alpha = 0.3f) }
    return when {
        tones.size == 4 -> toTones(palette, tones, darker = dim)
        dim -> palette.mapValues { (_, c) -> greyed(c) }
        else -> palette
    }
}

/** CSS grayscale(.8) brightness([light]) for one color: mostly grey, then darker. */
internal fun greyed(c: Color, light: Float = 0.7f): Color {
    val grey = 0.2126f * c.red + 0.7152f * c.green + 0.0722f * c.blue
    fun one(v: Float) = ((v + 0.8f * (grey - v)) * light).coerceIn(0f, 1f)
    return Color(one(c.red), one(c.green), one(c.blue), c.alpha)
}
