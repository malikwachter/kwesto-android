package de.kwesto.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Pixel pictures as text, copied from the server's app/static/sprites.js (COLORS and SPRITES there):
 * every letter is one pixel, "." stays empty. Only the ones the app draws itself: the hero and the
 * pets with their egg (widget "hero"). A new pet on the server: copy its grid here too, until then
 * the widget shows the egg.
 */
val SPRITE_COLORS = mapOf(
    'k' to Color(0xFF0E1024), 'w' to Color(0xFFE8E8F0), 'g' to Color(0xFF2FBF71), 'G' to Color(0xFF1E8A50),
    'y' to Color(0xFFF5C542), 'Y' to Color(0xFFB8892A), 'r' to Color(0xFFE2492F), 'R' to Color(0xFF9C2A1A),
    'b' to Color(0xFF4A7FB5), 'B' to Color(0xFF2C4F7C), 's' to Color(0xFFF2C29B), 'n' to Color(0xFF8A5A3B),
    'N' to Color(0xFF5A3A24), 'p' to Color(0xFFB9A3E3), 'P' to Color(0xFF7A5FB0), 'o' to Color(0xFFF08A3C),
    'a' to Color(0xFF9AA3B5), 'A' to Color(0xFF5D6478),
)

val SPRITES = mapOf(
    "hero" to listOf(
        "......kkkk......", "....kknnnnkk....", "...knnnnnnnnk...", "...knssssssnk...",
        "...kskssssksk...", "...kssssssssk...", "...kssrrrrssk...", "....kksssskk....",
        "...kbbbbbbbbk...", "..kbbbbyybbbbk..", "..ksbbbbbbbbsk..", "...kbbbbbbbbk...",
        "...kNNNkkNNNk...", "...kNNk..kNNk...", "..kkkkk..kkkkk..",
    ),
    "fox" to listOf(
        "k..........k", "kok......kok", "koo......ook", "koookkkkoook", "kooooooooook",
        "kookooookook", ".kwwwkkwwwk.", "..kwwwwwwk..", "...kooook...", "..koooooook.",
        "..kooooookwk", "..kkkkkkkk..",
    ),
    "owl" to listOf(
        "kk........kk", "knnkkkkkknnk", "knnnnnnnnnnk", "kwwwnnnnwwwk", "kwkwnnnnwkwk",
        "kwwwnyynwwwk", "knnnnyynnnnk", "knnssssssnnk", "knnssssssnnk", ".knnssssnnk.",
        "..kykkkkyk..", "..kkk..kkk..",
    ),
    "baby_dragon" to listOf(
        "..k......k..", "..kgk..kgk..", "..kggkkggk..", ".kggggggggk.", ".kgkggggkgk.",
        ".kggggggggk.", "..kgggggggk.", "kgkkyyyykkgk", "kggkyyyykggk", ".k.kyyyyk.k.",
        "...kggggkkk.", "...kk..kk...",
    ),
    "blob" to listOf(
        "............", "....kkkk....", "..kkbbbbkk..", ".kbbbbbbbbk.", ".kbwkbbwkbk.",
        ".kbbbbbbbbk.", "kbbbbkkbbbbk", "kbbbbbbbbbbk", "kBbbbbbbbbBk", "kBBBBBBBBBBk",
        ".kkkkkkkkkk.",
    ),
    "egg" to listOf(
        "...kkkk...", "..kwwwwk..", ".kwwwwwwk.", ".kwgwwwgk.", "kwwwwwwwwk",
        "kwwgwwgwwk", "kwwwwwwwwk", ".kwwwwwwk.", "..kkkkkk..",
    ),
)

/** The pets the app can draw (the server's PETS in items.py). */
val PET_SPRITES = setOf("fox", "owl", "baby_dragon", "blob")

/**
 * A picture's colors in a scheme: in four tones for Handheld, else its own. [dim] (a sad pet):
 * like the page's class "dim": one tone darker in four tones, else greyed out like style.css's
 * `.sad-image` (grayscale(.8) brightness(.7)).
 */
fun spriteColors(tones: List<Color>, dim: Boolean = false): Map<Char, Color> = when {
    tones.size == 4 -> toTones(SPRITE_COLORS, tones, darker = dim)
    dim -> SPRITE_COLORS.mapValues { (_, c) -> greyed(c) }
    else -> SPRITE_COLORS
}

/** CSS grayscale(.8) brightness(.7) for one color: mostly grey, then darker. */
internal fun greyed(c: Color): Color {
    val grey = 0.2126f * c.red + 0.7152f * c.green + 0.0722f * c.blue
    fun one(v: Float) = ((v + 0.8f * (grey - v)) * 0.7f).coerceIn(0f, 1f)
    return Color(one(c.red), one(c.green), one(c.blue), c.alpha)
}
