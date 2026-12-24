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
    // 20 × 23, its letters are body parts (HERO_COLORS), not colors: later hair, skin and gear can change.
    "hero" to listOf(
        "......iiiiiiii......", ".....ihhhhhhhhi.....", "....ihhhhhhhhhhi....", "....ihHhhhhhhHhi....",
        "....ihkksssskkhi....", "....tskwsssskwst....", "....uSssssssssSu....", "....tsssskksssst....",
        ".....uSssssssSu.....", "......ukSSSSku......", ".....dkcccccckd.....", "....dccccccccccd....",
        "....dcCccccccCcd....", "...dckcccccccckcd...", "...dckCccccccCkcd...", "...dckCCCCCCCCkcd...",
        "...tsknnnnnnnnkst...", "...ttdccccccccdtt...", "......DCCCCCCD......", "......lLLkkLLl......",
        "......lLLkkLLl......", ".....fFFFkkFFFf.....", ".....ffffffffff.....",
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
    "bowl" to listOf(   // the pet's food
        "...nnnnnn...", "..nonnonnn..", "kkkkkkkkkkkk", "krrrrrrrrrrk",
        "krrwwwwwwrrk", ".krrrrrrrrk.", ".kRRRRRRRRk.", "..kkkkkkkk..",
    ),
    "paw" to listOf(
        "...oo..oo...", "..ooo..ooo..", "..ooo..ooo..", "oo.o....o.oo", "ooo.oooo.ooo",
        ".oooooooooo.", "..oooooooo..", ".oooooooooo.", ".oooooooooo.", "..ooo..ooo..",
    ),
    // The pets once more: lonely (_low) and overjoyed (_joy).
    "fox_low" to listOf(
        "............", "............", ".kk......kk.", "kookkkkkkook", "kooooooooook",
        "kokkooookkok", ".kwwwkkwwwk.", "..kwwwwwwkb.", "..koooooook.", "..kooooookwk",
        "..kkkkkkkk..",
    ),
    "fox_joy" to listOf(
        "k..........k", "kok......kok", "koo......ook", "koookkkkoook", "kookooookook",
        "kokokookokok", ".kwwwkkwwwk.", "..kwwrrwwk..", "...kooook.wk", "..koooookwok",
        "..kooooookk.", "..kkkkkkkk..",
    ),
    "owl_low" to listOf(
        "............", ".kkkkkkkkkk.", "knnnnnnnnnnk", "knnnnnnnnnnk", "knnnnnnnnnnk",
        "knkkkyykkknk", "knbnnyynnnnk", "knnssssssnnk", "knnssssssnnk", ".knnssssnnk.",
        "..kykkkkyk..", "..kkk..kkk..",
    ),
    "owl_joy" to listOf(
        ".kk........kk.", ".knnkkkkkknnk.", ".knnnnnnnnnnk.", ".kwkwnnnnwkwk.", ".kkwknnnnkwkk.",
        "kkwwwnyynwwwkk", "knknnnyynnnknk", "knknssssssnknk", ".kknssssssnkk.", "..knnssssnnk..",
        "...kykkkkyk...", "...kkk..kkk...",
    ),
    "baby_dragon_low" to listOf(
        "............", "............", "..kk....kk..", ".kggkkkkggk.", ".kggggggggk.",
        ".kkkggggkkk.", ".kgbggggggk.", "..kggggggk..", ".kkkyyyykkk.", "kggkyyyykggk",
        ".kkkggggkkk.", "...kk..kk...",
    ),
    "baby_dragon_joy" to listOf(
        "..k......k..", "..kgk..kgk..", "..kggkkggk..", ".kggggggggk.", ".kgkggggkgk.",
        ".kkgkggkgkk.", "k.kggrrggk.k", "kgkkyyyykkgk", "kggkyyyykggk", ".k.kyyyyk.k.",
        "...kggggkkk.", "...kk..kk...",
    ),
    "blob_low" to listOf(
        "............", "............", "............", "............", "...kkkkkk...",
        ".kkbbbbbbkk.", "kbbbbbbbbbbk", "kbkkbbbbkkbk", "kbwbbkkbbbbk", "kBbbbbbbbbBk",
        "kBBBBBBBBBBk", ".kkkkkkkkkk.",
    ),
    "blob_joy" to listOf(
        "....kkkk....", "...kbbbbk...", "..kbbbbbbk..", ".kbkbbbbkbk.", ".kkbkbbkbkk.",
        ".kbbbrrbbbk.", ".kbbbbbbbbk.", "..kbbbbbbk..", ".kBbbbbbbBk.", "kBBBBBBBBBBk",
        ".kkkkkkkkkk.",
    ),
)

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

/**
 * The colors one picture uses: the hero its own letters over the usual ones, visiting people theirs
 * (ui/theme/GameSprites.kt), everything else the usual.
 */
fun spritePalette(name: String): Map<Char, Color> = when (name) {
    "hero" -> SPRITE_COLORS + HERO_COLORS
    "enc_friend" -> SPRITE_COLORS + HERO_COLORS + FRIEND_COLORS
    in ENC_PEOPLE -> SPRITE_COLORS + ENC_PEOPLE_COLORS
    else -> SPRITE_COLORS
}

/** The pets the app can draw (the server's PETS in items.py), each also as "_low" and "_joy". */
val PET_SPRITES = setOf("fox", "owl", "baby_dragon", "blob")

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
