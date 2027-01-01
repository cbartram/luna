package api.bot.script

import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.bot.Bot
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

/**
 * Which bots train Smithing on towards adamant and rune armour.
 *
 * @author cbartram
 */
internal class BotGoalsSmithTest {

    private fun bot(name: String, level: Int, likes: Boolean = true): Bot {
        val bot = mock(Bot::class.java, RETURNS_DEEP_STUBS)
        `when`(bot.isBot).thenReturn(true)
        `when`(bot.username).thenReturn(name)
        `when`(bot.preferences.skills).thenReturn(if (likes) setOf(Skill.SMITHING) else emptySet())
        `when`(bot.skill(Skill.SMITHING).staticLevel).thenReturn(level)
        return bot
    }

    @Test
    fun everyBotThatLikesSmithingAimsForTheArmour() {
        assertTrue((0 until 100).all { BotGoals.specialistSmith(bot("smith$it", 60)) })
    }

    @Test
    fun aBeginnerAndABotThatDoesNotLikeItDoNot() {
        assertFalse(BotGoals.specialistSmith(bot("smith", 20)))
        assertFalse(BotGoals.specialistSmith(bot("smith", 60, likes = false)))
    }
}
