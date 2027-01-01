package game.bot.scripts.combat

import api.bot.boss.BossTarget
import api.bot.script.InventoryProductionFixtures
import api.predef.*
import game.bot.scripts.NpcCombatScript
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.bot.Bot
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

/**
 * Checks when the bots in the lair of a Wilderness boss fight a player killer together, and when they get away.
 *
 * @author cbartram
 */
class LairPartyTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun load() = InventoryProductionFixtures.initialize()
    }

    private fun player(level: Int, health: Int = 99): Player {
        val player = mock(Player::class.java, RETURNS_DEEP_STUBS)
        `when`(player.combatLevel).thenReturn(level)
        `when`(player.health).thenReturn(health)
        `when`(player.skill(SKILL_HITPOINTS).staticLevel).thenReturn(99)
        return player
    }

    /** A bot after [boss]. */
    private fun bot(boss: BossTarget): Bot {
        val bot = InventoryProductionFixtures.bot()
        val trip = mock(NpcCombatScript::class.java)
        `when`(trip.bossTarget).thenReturn(boss)
        `when`(bot.scriptStack.scripts).thenReturn(listOf(trip))
        return bot
    }

    @Test
    fun aBotOnAnotherTripHasNoLairParty() {
        val (first, second) = List(2) { bot(BossTarget.CHAOS_ELEMENTAL) }
        assertNull(LairParty.targetOf(first))
        assertNull(LairParty.targetOf(player(100)))
        assertFalse(LairParty.together(first, second))
        assertNull(LairParty.answer(first, player(100)))
    }

    @Test
    fun aPartyFightsAPlayerKillerThatIsWeaker() {
        assertTrue(LairParty.isStronger(List(3) { player(90) }, listOf(player(126)), 0.0))
        assertFalse(LairParty.isStronger(List(2) { player(90) }, List(3) { player(100) }, 1.0))
    }

    @Test
    fun aPartyThatTheBossHasWornDownGetsAway() {
        assertFalse(LairParty.isStronger(List(3) { player(90, health = 30) }, listOf(player(126)), 1.0))
    }

    @Test
    fun confidenceDecidesAnEvenFight() {
        val party = List(2) { player(100) }
        val enemies = List(2) { player(100) }
        assertTrue(LairParty.isStronger(party, enemies, 1.0))
        assertFalse(LairParty.isStronger(party, enemies, 0.0))
    }
}
