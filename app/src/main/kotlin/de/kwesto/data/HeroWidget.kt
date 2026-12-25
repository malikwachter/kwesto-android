package de.kwesto.data

import org.json.JSONObject

/**
 * The home screen widget "hero" (widget/HeroWidget.kt): level, HP, XP, gold and the pet, only to read.
 * Its values are the server's `hero` (asked with ?hero=1 only while such a widget is placed). Here only
 * what decides what it draws; the drawing itself is in widget/.
 */

/**
 * The pet as the server sends it; [species] names its picture (sprites.js on the server). [mood] (servers from
 * 0.14 on): [PET_LONELY], [PET_OVERJOYED] or null; [until] = the last game day of the joy. A lonely pet is
 * [sad] too, for apps that know only that. [care] (0 to 100) and [birthday], also from 0.14 on, are for the
 * widget "Pet & boss" (data/StageWidget.kt). [food]: bowls in the bag, [feed]: can it eat one now ([FEED_NOW]) or
 * what is in the way; also from 0.14 on, null before. [feedCare]: the care it eats from. [age]: what you have seen it
 * as, never worked out from [level]. [wish]: the quest it wishes for today, null on most days.
 */
data class HeroPet(
    val species: String, val name: String?, val level: Int, val sad: Boolean, val mood: String? = null, val until: String? = null,
    val care: Int? = null, val birthday: Boolean = false, val food: Int = 0, val feed: String? = null,
    val feedCare: Int = FEED_FROM_CARE, val age: PetAge = PetAge.GROWN, val wish: PetWish? = null,
)

/** One of today's quests, picked by the server on some mornings; [done] = it came true. */
data class PetWish(val id: Long, val title: String, val done: Boolean)

/** How old it looks, with the [ending] of its picture's name. A server before 0.14 has only grown ones. */
enum class PetAge(val ending: String) { BABY("_baby"), GROWN(""), OLD("_old") }

const val PET_LONELY = "lonely"
const val PET_OVERJOYED = "overjoyed"

/** The server's words for [HeroPet.feed]: it can eat, had something today, its care is too low, it is lonely. */
const val FEED_NOW = "now"
const val FEED_FED = "fed"
const val FEED_CARE = "care"
const val FEED_LONELY = "lonely"

/** From this much care (percent) on the pet eats, if the server doesn't say it itself (`feed_care`, from 0.14 on). */
const val FEED_FROM_CARE = 75

/**
 * [pet] null: no pet yet. [egg]: the first boss dropped one that waits to be opened in the game; null: a server before
 * 0.14, which doesn't say. [gold] below 0 is a debt.
 */
data class HeroCard(
    val level: Int,
    val xp: Int,
    val xpNeeded: Int,
    val hp: Int,
    val hpMax: Int,
    val gold: Int,
    val pet: HeroPet?,
    val egg: Boolean? = null,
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
            mood = it.optString("mood").takeIf { mood -> mood == PET_LONELY || mood == PET_OVERJOYED },   // a later one: as without
            until = if (it.isNull("until")) null else it.optString("until").ifEmpty { null },
            care = it.intOrNull("care"),
            birthday = it.optBoolean("birthday", false),
            food = it.optInt("food", 0),
            feed = if (it.isNull("feed")) null else it.optString("feed").ifEmpty { null },
            feedCare = it.optInt("feed_care", FEED_FROM_CARE),
            age = PetAge.entries.firstOrNull { age -> age.name.equals(it.optString("age"), ignoreCase = true) } ?: PetAge.GROWN,
            wish = it.optJSONObject("wish")?.let { w -> PetWish(w.optLong("id"), w.optString("title"), w.optBoolean("done")) },
        )
    },
    egg = if (h.has("egg")) h.optBoolean("egg") else null,
)

/**
 * The hero of the kept answer as it is [now]: without a new answer (offline) the pet's joy still ends after
 * its last day, a wish is only for its own day, and a pet that was full is hungry again the next day, as far as its care allows. Being lonely has no
 * end of its own, only the server knows when a day counts.
 */
fun heroNow(kept: KeptReminders, now: Long): HeroCard? {
    val hero = kept.answer?.hero ?: return null
    var pet = hero.pet ?: return hero
    val clock = dayClock(kept.text, kept.receivedAt)
    val today = gameDayAt(clock, now) ?: return hero
    if (pet.until?.let { today > it } == true) pet = pet.copy(mood = null, until = null)   // ISO dates sort like days
    if (today != clock?.day) pet = pet.copy(wish = null)
    if (pet.feed == FEED_FED && today != clock?.day) pet = pet.copy(feed = if ((pet.care ?: 0) >= pet.feedCare) FEED_NOW else FEED_CARE)
    return hero.copy(pet = pet)
}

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
fun widgetQuery(
    home: Boolean = false, hero: Boolean = false, boss: Boolean = false, habits: Boolean = false, streak: Boolean = false,
    projects: Boolean = false,
): String =
    listOfNotNull(
        "home=1".takeIf { home }, "hero=1".takeIf { hero }, "boss=1".takeIf { boss }, "habits=1".takeIf { habits },
        "streak=1".takeIf { streak }, "projects=1".takeIf { projects },
    ).joinToString("&").let { if (it.isEmpty()) "" else "?$it" }

/** Stands for the pet that is still to come (P1, like on the hero page). */
const val PET_TO_COME = "paw"

/**
 * The pet's picture: its species at its age, or the egg for a species this app doesn't know yet. Without a pet the egg as well,
 * but only if there is one: with [egg] false the first boss hasn't dropped it yet, then it is a paw.
 */
fun petSprite(pet: HeroPet?, known: Set<String>, egg: Boolean? = null): String =
    pet?.takeIf { it.species in known }?.let { it.species + it.age.ending } ?: if (pet == null && egg == false) PET_TO_COME else "egg"

/** The pet's picture in its mood, like petLook() on the page: closed eyes while lonely, beaming while overjoyed. */
fun petLook(pet: HeroPet?, known: Set<String>, egg: Boolean? = null): String {
    val sprite = petSprite(pet, known, egg)
    return when {
        sprite == "egg" || sprite == PET_TO_COME -> sprite
        pet?.mood == PET_LONELY -> sprite + PetMood.LONELY.look
        pet?.mood == PET_OVERJOYED -> sprite + PetMood.OVERJOYED.look
        else -> sprite
    }
}

/** Sad after a death: without its color. A lonely pet keeps it, it has a picture of its own. */
fun petGrey(pet: HeroPet?): Boolean = pet?.sad == true && pet.mood == null
