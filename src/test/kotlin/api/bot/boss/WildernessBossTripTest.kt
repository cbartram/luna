package api.bot.boss

import api.bot.script.InventoryProductionFixtures
import api.predef.*
import game.combat.npcHooks.chaosFanatic.ChaosFanaticAttack
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.World
import io.luna.game.model.mob.MobList
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.bot.Bot
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

/**
 * Checks when a bot sets off for a boss of the open Wilderness, and when it makes way for a player.
 *
 * @author cbartram
 */
class WildernessBossTripTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun fixtures() = InventoryProductionFixtures.initializeCombat()
    }

    private val target = BossTarget.CHAOS_FANATIC
    private val place = target.zone.inside
    private val away = Position(3094, 3493)
    private val before: MobList<Player>? = world.players
    private val players = ArrayList<Player>()
    private lateinit var bot: Bot

    @BeforeEach
    fun crowd() {
        @Suppress("UNCHECKED_CAST")
        val list = mock(MobList::class.java) as MobList<Player>
        `when`(list.iterator()).thenAnswer { players.iterator() }
        `when`(world.players).thenReturn(list)
        bot = InventoryProductionFixtures.bot()
        `when`(bot.position).thenReturn(place)
        `when`(bot.world.currentTick).thenReturn(100L)
        `when`(bot.combat.target).thenReturn(null)
        `when`(bot.combat.lastCombatWith).thenReturn(null)
        players += bot
    }

    @AfterEach
    fun restore() {
        `when`(world.players).thenReturn(before)
    }

    private fun player(at: Position) = mock(Player::class.java).also {
        `when`(it.position).thenReturn(at)
        `when`(it.state).thenReturn(EntityState.ACTIVE)
        players += it
    }

    @Test
    fun `a bot sets off only if nobody is with the boss`() {
        assertTrue(WildernessBossTrip.isFree(bot, target))
        player(away)
        assertTrue(WildernessBossTrip.isFree(bot, target))
        player(place.translate(3, 3))
        assertFalse(WildernessBossTrip.isFree(bot, target))
        assertTrue(WildernessBossTrip.isFree(bot, BossTarget.CRAZY_ARCHAEOLOGIST))
        assertTrue(WildernessBossTrip.isFree(bot, BossTarget.MOLE))
    }

    @Test
    fun `a bot makes way for a player between two fights`() {
        val fight = WildernessBossFight(bot, target)
        assertFalse(fight.makesWay())
        player(place.translate(3, 3))
        assertTrue(fight.makesWay())

        val fanatic = mock(Npc::class.java)
        `when`(fanatic.id).thenReturn(ChaosFanaticAttack.CHAOS_FANATIC)
        `when`(fanatic.isAlive).thenReturn(true)
        `when`(bot.combat.target).thenReturn(fanatic)
        `when`(bot.combat.inCombat()).thenReturn(true)
        assertFalse(fight.makesWay())

        // He is dead, and the bot has a moment to pick up its loot.
        `when`(fanatic.isAlive).thenReturn(false)
        `when`(bot.world.currentTick).thenReturn(100L + WildernessBossFight.YIELD_TICKS)
        assertFalse(fight.makesWay())
        `when`(bot.world.currentTick).thenReturn(101L + WildernessBossFight.YIELD_TICKS)
        assertTrue(fight.makesWay())
    }

    @Test
    fun `other bots on their way through do not make it leave`() {
        val other = InventoryProductionFixtures.bot()
        `when`(other.position).thenReturn(place)
        players += other
        assertFalse(WildernessBossFight(bot, target).makesWay())
    }
}
