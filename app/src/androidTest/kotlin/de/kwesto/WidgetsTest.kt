package de.kwesto

import androidx.test.ext.junit.runners.AndroidJUnit4
import de.kwesto.reminders.Notices
import de.kwesto.reminders.Reminding
import de.kwesto.widget.BossWidgetReceiver
import de.kwesto.widget.HeroWidgetReceiver
import de.kwesto.widget.PetWidgetReceiver
import de.kwesto.widget.ProjectWidgetReceiver
import de.kwesto.widget.StageWidgetReceiver
import de.kwesto.widget.StreakWidgetReceiver
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The widgets that show something: hero, pet, boss and the stage with both. The habit widgets are in HabitWidgetsTest. */
@RunWith(AndroidJUnit4::class)
class WidgetsTest : WidgetHostTest() {
    private fun answer(json: String) {
        logInQuietly()
        server.widget = json
        runBlocking { Reminding.refresh(context) }
    }

    @Test
    fun loggedOutTheWidgetAsksForALogin() {
        place(HeroWidgetReceiver::class.java).says(text(R.string.widget_logged_out), text(R.string.widget_log_in))
    }

    @Test
    fun theHeroShowsItsValuesAndOpensTheGame() {
        val hero = place(HeroWidgetReceiver::class.java)
        answer(HERO)
        val gold = hero.says(text(R.string.hero_gold_value, 321), "12")
        assertTrue("The app did not ask for the hero", server.requests.any { "/api/widget" in it.line && "hero=1" in it.line })
        tap(gold)
        see(PracticeServer.GAME)
        see("jump: today")
    }

    /** Wide enough for words: 22 days, and today's third quest makes it 23. */
    @Test
    fun theStreakSaysWhatTodayNeeds() {
        fun with(done: Int, met: Boolean) = """{"reminders": [], "last_auto_battle": null,
            "streak": {"days": 22, "done": $done, "needed": 3, "met": $met, "counted": false}}"""
        val streak = place(StreakWidgetReceiver::class.java, width = 200, height = 90)
        answer(with(1, false))
        streak.says("22", context.resources.getQuantityString(R.plurals.streak_missing, 2, 2))
        assertTrue("The app did not ask for the streak", server.requests.any { "/api/widget" in it.line && "streak=1" in it.line })
        answer(with(3, true))
        tap(streak.says("23", text(R.string.streak_counts)))
        see("jump: today")
    }

    /** The project is chosen in the widget's window; a tap lets the hammer strike and then opens the game. */
    @Test
    fun aProjectIsChosenAndOpensTheGame() {
        val project = place(ProjectWidgetReceiver::class.java, width = 320, height = 150)
        answer(PROJECTS)
        tap(project.says(text(R.string.project_none_chosen)))
        see("Move house").click()
        seeButton(text(R.string.hero_settings_done)).click()
        tap(project.says("Pack the kitchen", "Move house", "8/14", text(R.string.project_on_track)))
        see("jump: today")
        assertTrue("The app did not ask for the projects", server.requests.any { "projects=1" in it.line })

        answer(PROJECTS.replace("\"id\": 4", "\"id\": 5"))
        project.says(text(R.string.project_gone))
    }

    @Test
    fun thePetShowsItsNameAndLevel() {
        val pet = place(PetWidgetReceiver::class.java)
        answer(HERO)
        tap(pet.says("Mio · " + text(R.string.hero_level, 4)))
        see(PracticeServer.GAME)
    }

    @Test
    fun thePetTellsWhenItIsLonelyOrOverjoyed() {
        val pet = place(PetWidgetReceiver::class.java)
        answer(HERO.replace("\"sad\": false", "\"sad\": true, \"mood\": \"lonely\", \"until\": null"))
        pet.button("Mio, " + text(R.string.pet_lonely))
        // More XP than before keeps it awake, so this also holds in the pet's night.
        answer(HERO.replace("\"xp\": 40", "\"xp\": 60").replace("\"sad\": false", "\"sad\": false, \"mood\": \"overjoyed\", \"until\": \"2099-01-01\""))
        pet.button("Mio, " + text(R.string.pet_overjoyed))
    }

    /** "egg": false: the first boss hasn't dropped one yet. */
    @Test
    fun beforeTheFirstWinThereIsNoPetAndNoEgg() {
        val pet = place(PetWidgetReceiver::class.java)
        answer(HERO.replace(Regex("\"pet\": \\{[^}]*\\}"), "\"pet\": null, \"egg\": false"))
        pet.says(text(R.string.pet_none))
        tap(pet.button(text(R.string.pet_none)))
        see("jump: today")
    }

    /** A newer server's pet: the app has no picture for it, so it is an egg, also for TalkBack. */
    @Test
    fun anUnknownPetIsAnEgg() {
        val pet = place(PetWidgetReceiver::class.java)
        answer(HERO.replace("\"cat\"", "\"from_a_newer_server\"").replace("\"sad\": false", "\"sad\": true"))
        pet.says("Mio · " + text(R.string.hero_level, 4))
        pet.button("Mio, " + text(R.string.pet_egg))
    }

    @Test
    fun theBossShowsTonightsHitsAndOpensTheBattle() {
        val boss = place(BossWidgetReceiver::class.java)
        answer("""{"reminders": [], "last_auto_battle": null, "boss": {"key": "dust_dragon", "hp": 80, "hp_max": 120,
            "threatened_hits": 3, "battle_until": 7200, "paused": false}}""")
        val name = boss.says(text(R.string.boss_dust_dragon), context.resources.getQuantityString(R.plurals.boss_hits, 3, 3))
        tap(name)
        see("jump: battle")
    }

    /** "boss": null: just beaten. The encounter stays, and there is no battle to open. */
    @Test
    fun afterAWinTheEncounterStillWaits() {
        val boss = place(BossWidgetReceiver::class.java)
        answer("""{"reminders": [], "last_auto_battle": null, "boss": null, "first_day": false,
            "encounter": {"id": 7, "key": "robber"}, "encounter_notify": false}""")
        val waits = Notices.encounterTitle(context, "robber")
        boss.says(waits)
        tap(boss.says(text(R.string.stage_won).uppercase()))
        see("jump: today")
        tap(boss.button(waits))
        see("jump: encounter")
    }

    @Test
    fun aNewGamesFirstDayHasNoBattle() {
        val boss = place(BossWidgetReceiver::class.java)
        answer("""{"reminders": [], "last_auto_battle": null, "boss": null, "first_day": true}""")
        tap(boss.says(text(R.string.stage_first_day)))
        see("jump: today")
    }

    /** The picture itself can't be read, but TalkBack hears it, and each part opens its own page. */
    @Test
    fun theStageShowsPetAndBossAndEachPartOpensItsPage() {
        val stage = place(StageWidgetReceiver::class.java, width = 360, height = 200)
        answer(STAGE)
        val land = stage.button(text(R.string.stage_care, 82))
        assertTrue("The app did not ask for hero and boss", server.requests.any { "hero=1" in it.line && "boss=1" in it.line })
        stage.button("Mio, " + text(R.string.pet_happy))
        val days = context.resources.getQuantityString(R.plurals.stage_days, 4, 4)
        tap(stage.button(text(R.string.boss_dust_dragon) + ", " + text(R.string.hero_hp) + " 80/120, " + days))
        see("jump: battle")
        tap(land)
        see("jump: today")
    }

    /** While there is food its bowl stands in both widgets of the pet. A tap feeds nothing yet, it opens the quest page. */
    @Test
    fun theBowlOpensTheQuestPage() {
        fun with(feed: String) = STAGE.replace("\"birthday\": false", "\"birthday\": false, \"food\": 2, \"feed\": \"$feed\"")
        val stage = place(StageWidgetReceiver::class.java, width = 360, height = 200)
        val pet = place(PetWidgetReceiver::class.java)
        val words = text(R.string.feed_pet, "Mio", 2)
        answer(with("fed"))
        stage.button(words + ", " + text(R.string.feed_fed))
        answer(with("now"))
        stage.button(words)
        tap(pet.button(words))
        see("jump: today")
    }

    /** "boss": null: just beaten, nothing opens the battle any more. */
    @Test
    fun afterAWinTheStageIsAllYours() {
        val stage = place(StageWidgetReceiver::class.java, width = 360, height = 200)
        answer(STAGE.replace(Regex("\"boss\": \\{[^}]*\\}"), "\"boss\": null, \"first_day\": false"))
        tap(stage.button(text(R.string.stage_won) + ", " + text(R.string.stage_care, 82)))
        see("jump: today")
    }

    /** A server before 0.14 sends no days and no care: only the way into the game. */
    @Test
    fun theStageNeedsANewerServer() {
        val stage = place(StageWidgetReceiver::class.java, width = 360, height = 200)
        answer(STAGE.replace(", \"days_left\": 4", ""))
        stage.says(text(R.string.now_open_game))
    }

    private companion object {
        const val PROJECTS = """{"reminders": [], "last_auto_battle": null, "today": {"day": "2026-12-26", "until": 7200},
            "projects": [{"id": 4, "title": "Move house", "done": 8, "total": 14, "start": "2026-12-01", "deadline": "2027-01-05",
            "days_left": 10, "plan": "ok", "behind_days": 0, "asked": 7, "checks": [{"day": "2026-12-30", "result": "open", "need": 10},
            {"day": "2027-01-05", "result": "open", "need": 14}], "working": {"id": 9, "title": "Pack the kitchen"}}]}"""
        const val HERO = """{"reminders": [], "last_auto_battle": null, "hero": {"level": 12, "xp": 40, "xp_needed": 100,
            "hp": 41, "hp_max": 60, "gold": 321, "pet": {"species": "cat", "name": "Mio", "level": 4, "sad": false}}}"""
        const val STAGE = """{"reminders": [], "last_auto_battle": null, "paused": false,
            "calendar": {"day": "2026-12-24", "moon": null, "events": [], "season": "winter"},
            "hero": {"level": 12, "xp": 40, "xp_needed": 100, "hp": 41, "hp_max": 60, "gold": 321, "pet": {"species": "fox",
            "name": "Mio", "level": 4, "sad": false, "mood": null, "until": null, "care": 82, "birthday": false}},
            "boss": {"key": "dust_dragon", "hp": 80, "hp_max": 120, "threatened_hits": 0, "battle_until": 7200, "paused": false, "days_left": 4}}"""
    }
}
