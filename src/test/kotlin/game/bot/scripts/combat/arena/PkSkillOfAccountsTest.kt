package game.bot.scripts.combat.arena

import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.brain.BotPersonality
import io.luna.game.model.mob.bot.brain.BotPkSkill.Area
import io.luna.game.model.mob.bot.brain.BotPkSkill.Kind
import io.luna.game.model.mob.bot.brain.BotPreference
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Checks which skill at fighting players the accounts of bots get, and that they keep it.
 *
 * @author cbartram
 */
class PkSkillOfAccountsTest {

    private val manager = PkArena.context.world.botManager.personalityManager

    private fun account(): Bot {
        val personality = BotPersonality.Builder(manager).randomize().build()
        return Bot.Builder(PkArena.context).setUsername("account").setTemporary().setPersonality(personality)
            .setPreferences(BotPreference.Builder(manager, personality).randomizeSmart().build()).build()
    }

    @Test
    fun onlyHuntersBecomeMasters() {
        val (hunters, others) = List(3_000) { account().preferences }.partition { it.pk != null }
        assertTrue(hunters.size > 100 && others.size > 100, "${hunters.size} hunters and ${others.size} others")
        assertTrue(hunters.any { it.pkSkill.kind() == Kind.MASTER })
        assertTrue(others.none { it.pkSkill.kind() == Kind.MASTER })
        assertTrue(others.count { it.pkSkill.kind() <= Kind.ORDINARY } > others.size * 0.94)
    }

    @Test
    fun anAccountKeepsItsSkill() {
        val bot = account()
        val saved = bot.preferences.save()
        assertTrue(saved.has("pkSkill"))
        val again = account()
        again.preferences.load(saved)
        for (area in Area.entries) {
            assertEquals(bot.preferences.pkSkill.level(area), again.preferences.pkSkill.level(area), 1e-9)
        }
    }

    @Test
    fun anOldAccountGetsASkillOnceAndKeepsIt() {
        val old = account().preferences.save().apply { remove("pkSkill") }
        val bot = account()
        bot.preferences.load(old)
        val first = bot.preferences.save().getAsJsonObject("pkSkill")
        assertEquals(first, bot.preferences.save().getAsJsonObject("pkSkill"))
        val next = account()
        next.preferences.load(bot.preferences.save())
        assertEquals(first, next.preferences.save().getAsJsonObject("pkSkill"))
    }
}
