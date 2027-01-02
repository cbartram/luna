package api.bot.boss

import api.bot.script.InventoryProductionFixtures
import api.predef.*
import game.combat.npcHooks.chaosFanatic.ChaosFanaticAttack
import game.combat.npcHooks.venenatis.Spindel
import game.combat.npcHooks.venenatis.Venenatis
import game.combat.npcHooks.vetion.Calvarion
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.World
import io.luna.game.model.item.GroundItem
import io.luna.game.model.item.Item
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

    private fun npc(id: Int) = mock(Npc::class.java).also {
        `when`(it.id).thenReturn(id)
        `when`(it.isAlive).thenReturn(true)
    }

    @Test
    fun `a bot stays for another fight only with most of its food and doses`() {
        fun carrying(sharks: Int, potions: Int): Bot = InventoryProductionFixtures.bot().also { other ->
            repeat(sharks) { InventoryProductionFixtures.inventory(other, Item(385)) }
            repeat(potions) { InventoryProductionFixtures.inventory(other, Item(2434)) }
        }
        assertTrue(WildernessBossTrip.enoughForAnother(carrying(20, 4), BossTarget.ARTIO, 4))
        assertFalse(WildernessBossTrip.enoughForAnother(carrying(5, 4), BossTarget.ARTIO, 4))
        assertFalse(WildernessBossTrip.enoughForAnother(carrying(20, 2), BossTarget.ARTIO, 4))

        // A party packs six potions, which are 24 doses, and each fight takes about 12 of them.
        fun stays(sharks: Int, potions: Int) =
            WildernessBossTrip.enoughForAnotherInParty(carrying(sharks, potions), BossTarget.VENENATIS, 6)
        assertTrue(stays(sharks = 17, potions = 3))
        assertTrue(stays(sharks = 17, potions = 2))
        assertFalse(stays(sharks = 14, potions = 1))
        assertFalse(stays(sharks = 5, potions = 3))
        assertTrue(WildernessBossTrip.sparesDoses(carrying(0, 3), 6))
        assertFalse(WildernessBossTrip.sparesDoses(carrying(0, 2), 6))
    }

    @Test
    fun `a bot does not go home while its loot lies on the floor`() {
        val loot = listOf(mock(GroundItem::class.java))
        assertTrue(WildernessBossTrip.staysForLoot(loot, { true }, attacked = false))
        assertFalse(WildernessBossTrip.staysForLoot(loot, { true }, attacked = true))
        assertFalse(WildernessBossTrip.staysForLoot(loot, { false }, attacked = false))
        assertFalse(WildernessBossTrip.staysForLoot(emptyList(), { true }, attacked = false))
    }

    @Test
    fun `one bot at a time goes into each lair`() {
        val lairs = listOf(BossTarget.CALVARION, BossTarget.ARTIO, BossTarget.SPINDEL)
        for (lair in lairs) assertTrue(WildernessBossTrip.isFree(bot, lair)) { "$lair" }
        player(BossTarget.ARTIO.zone.inside)
        assertFalse(WildernessBossTrip.isFree(bot, BossTarget.ARTIO))
        assertTrue(WildernessBossTrip.isFree(bot, BossTarget.CALVARION))
        assertTrue(WildernessBossTrip.isFree(bot, BossTarget.SPINDEL))
    }

    @Test
    fun `a bot attacks the hounds but not Calvar'ion while they guard him`() {
        val boss = npc(Calvarion.STATS.first)
        val hound = npc(Calvarion.STATS.hounds)
        val around = arrayListOf(boss)
        val fight = VetionBotFight(bot, false, BossTarget.CALVARION) { test -> around.filter(test) }
        assertTrue(fight.canAttack(boss, null))
        around += hound
        assertTrue(fight.canAttack(hound, null))
        assertFalse(fight.canAttack(boss, null))
        `when`(hound.isAlive).thenReturn(false)
        assertTrue(fight.canAttack(boss, null))
    }

    @Test
    fun `a bot may attack Spindel and her spiderlings`() {
        val spiderling = npc(Spindel.SPIDERLING)
        val fight = LairBossFight(bot, BossTarget.SPINDEL) { test -> listOf(spiderling).filter(test) }
        assertTrue(fight.canAttack(spiderling, null))
        assertTrue(fight.canAttack(npc(Spindel.ID), null))
        assertFalse(fight.canAttack(npc(Calvarion.STATS.hounds), null))
    }

    @Test
    fun `a bot of a party may attack Venenatis and her spiderlings`() {
        val fight = LairBossFight(bot, BossTarget.VENENATIS) { test -> emptyList<Npc>().filter(test) }
        assertTrue(fight.canAttack(npc(Venenatis.SPIDERLING), null))
        assertTrue(fight.canAttack(npc(Venenatis.ID), null))
        assertFalse(fight.canAttack(npc(Calvarion.STATS.hounds), null))
    }

    @Test
    fun `other bots on their way through do not make it leave`() {
        val other = InventoryProductionFixtures.bot()
        `when`(other.position).thenReturn(place)
        players += other
        assertFalse(WildernessBossFight(bot, target).makesWay())
    }
}
