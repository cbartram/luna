package game.content.wildernessLairs

import api.bot.script.InventoryProductionFixtures
import api.predef.*
import io.luna.game.model.mob.bot.Bot
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.Mockito.`when`
import org.mockito.Mockito.atLeastOnce
import org.mockito.Mockito.never
import org.mockito.Mockito.verify

/**
 * Checks when the Escape Caves drain prayer and run energy.
 *
 * @author cbartram
 */
class EscapeCavesTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun load() = InventoryProductionFixtures.initialize()
    }

    private var points = 0

    /** A bot with [prayer] points, which change as the caves drain them. */
    private fun bot(prayer: Int): Bot {
        points = prayer
        val bot = InventoryProductionFixtures.bot()
        `when`(bot.isAlive).thenReturn(true)
        val skill = bot.skill(SKILL_PRAYER)
        `when`(skill.level).thenAnswer { points }
        `when`(skill.setLevel(anyInt())).thenAnswer { points = it.getArgument(0); null }
        return bot
    }

    private fun stay(bot: Bot, ticks: Int) = repeat(ticks) { EscapeCaves.process(bot) }

    @Test
    fun theDrainStartsAtOnceForWhoComesFromTheSurface() {
        val bot = bot(40)
        EscapeCaves.fromSurface(bot)
        EscapeCaves.enter(bot)
        stay(bot, EscapeCaves.INTERVAL * 4)
        assertEquals(36, points)
    }

    @Test
    fun whoEscapesFromALairHasHalfAMinute() {
        val bot = bot(40)
        EscapeCaves.enter(bot)
        stay(bot, EscapeCaves.GRACE - 1)
        assertEquals(40, points)
        stay(bot, 1 + EscapeCaves.INTERVAL)
        assertEquals(38, points)
    }

    @Test
    fun aNewLoginDoesNotStartTheHalfMinuteAgain() {
        val bot = bot(40)
        EscapeCaves.fromSurface(bot)
        EscapeCaves.enter(bot)
        stay(bot, EscapeCaves.INTERVAL - 1)
        EscapeCaves.enter(bot)
        stay(bot, 1)
        assertEquals(39, points)

        EscapeCaves.exit(bot)
        EscapeCaves.enter(bot)
        stay(bot, EscapeCaves.GRACE - 1)
        assertEquals(39, points)
    }

    @Test
    fun theLastPointTurnsThePrayersOff() {
        val bot = bot(2)
        EscapeCaves.fromSurface(bot)
        EscapeCaves.enter(bot)
        stay(bot, EscapeCaves.INTERVAL)
        verify(bot.combat.prayers, never()).deactivateAll()
        stay(bot, EscapeCaves.INTERVAL * 3)
        assertEquals(0, points)
        verify(bot.combat.prayers, atLeastOnce()).deactivateAll()
    }
}
