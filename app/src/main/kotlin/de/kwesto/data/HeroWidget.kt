package de.kwesto.data

import org.json.JSONObject

/**
 * The home screen widget "hero" (widget/HeroWidget.kt): level, HP, XP, gold and the pet, only to read.
 * Its values are the server's `hero` (asked with ?hero=1 only while such a widget is placed). Here only
 * what decides what it draws; the drawing itself is in widget/.
 */

/** The pet as the server sends it; [species] names its picture (sprites.js on the server). */
data class HeroPet(val species: String, val name: String?, val level: Int, val sad: Boolean)

/** [pet] null: no pet yet (before the first boss), the widget shows the egg. [gold] below 0 is a debt. */
data class HeroCard(
    val level: Int,
    val xp: Int,
    val xpNeeded: Int,
    val hp: Int,
    val hpMax: Int,
    val gold: Int,
    val pet: HeroPet?,
)

/** The server's `hero`, from v0.9 on. Missing values count as 0: an odd answer never breaks the widget. */
internal fun parseHero(h: JSONObject): HeroCard = HeroCard(
    level = h.optInt("level", 1),
    xp = h.optInt("xp", 0),
    xpNeeded = h.optInt("xp_needed", 0),
    hp = h.optInt("hp", 0),
    hpMax = h.optInt("hp_max", 0),
    gold = h.optInt("gold", 0),
    pet = h.optJSONObject("pet")?.let {
        HeroPet(
            species = it.optString("species"),
            name = if (it.isNull("name")) null else it.optString("name").ifEmpty { null },
            level = it.optInt("level", 1),
            sad = it.optBoolean("sad", false),
        )
    },
)

/**
 * The widget's three looks, by its size (drafts H2, H1, H3). Tall enough: hero and pet
 * with the bars ([FULL]). Low: one flat line ([WIDE]). Low and narrow: a small tile ([TILE]).
 */
enum class HeroLayout { FULL, WIDE, TILE }

/** Below this height (dp) the widget gets flat; below this width it becomes the tile. */
const val HERO_FULL_MIN_HEIGHT = 170
const val HERO_WIDE_MIN_WIDTH = 190

fun heroLayout(widthDp: Float, heightDp: Float): HeroLayout = when {
    widthDp < HERO_WIDE_MIN_WIDTH -> HeroLayout.TILE
    heightDp < HERO_FULL_MIN_HEIGHT -> HeroLayout.WIDE
    else -> HeroLayout.FULL
}

/** The widget's own setting (chosen when placing it, or later by holding it): who the small looks show. */
enum class HeroCompact { PET, HERO }

/** Stored as text, so an unknown value (an older app reading a newer one) falls back to the pet. */
fun heroCompactOf(text: String?): HeroCompact = HeroCompact.entries.firstOrNull { it.name == text } ?: HeroCompact.PET

/** How full a bar is, 0..1. A max of 0 (an odd answer) draws an empty bar instead of dividing by 0. */
fun barFill(value: Int, max: Int): Float = if (max <= 0) 0f else (value.toFloat() / max).coerceIn(0f, 1f)

/** The part after `/api/widget`: only what a placed widget needs, e.g. `?home=1&hero=1`. */
fun widgetQuery(home: Boolean, hero: Boolean, boss: Boolean = false, habits: Boolean = false): String =
    listOfNotNull("home=1".takeIf { home }, "hero=1".takeIf { hero }, "boss=1".takeIf { boss }, "habits=1".takeIf { habits })
        .joinToString("&").let { if (it.isEmpty()) "" else "?$it" }

/** The pet's picture: its species, or the egg without a pet or for a species this app doesn't know yet. */
fun petSprite(pet: HeroPet?, known: Set<String>): String = pet?.species?.takeIf { it in known } ?: "egg"
