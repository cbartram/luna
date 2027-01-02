package game.bot.scripts.combat.npc

import api.bot.action.CombatLoadout
import api.bot.script.InventoryProductionFixtures
import api.bot.zone.SubZone
import api.predef.*
import game.bot.scripts.NpcCombatScript
import game.content.wildernessLairs.LairFee
import game.content.wildernessLairs.LairFee.lairFeePaid
import game.content.wildernessLairs.WildernessLair
import game.content.wildernessLairs.WildernessLairs
import game.content.wildernessLairs.WildernessLairs.lairDiedAt
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Item
import io.luna.game.model.mob.bot.Bot
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`
import org.mockito.Mockito.mock
import kotlin.time.Duration.Companion.minutes

/**
 * Checks when bots go to the lairs of the Wilderness bosses, and what they wear there.
 *
 * @author cbartram
 */
class LairTripsTest {

    companion object {
        private const val COINS = 995

        @JvmStatic
        @BeforeAll
        fun load() = InventoryProductionFixtures.initializeCombat()
    }

    @BeforeEach
    fun open() {
        WildernessLair.allOpen = true
    }

    @AfterEach
    fun close() {
        WildernessLair.allOpen = false
    }

    private fun bot(coins: Int): Bot = InventoryProductionFixtures.bot().also {
        `when`(it.isBot).thenReturn(true)
        `when`(it.combatLevel).thenReturn(100)
        InventoryProductionFixtures.bank(it, Item(COINS, coins))
    }

    private fun died(bot: Bot, minutes: Int) {
        bot.lairDiedAt = System.currentTimeMillis() - minutes.minutes.inWholeMilliseconds
    }

    @Test
    fun everyBossLairHasAZoneThatItsDoorLeadsTo() {
        assertEquals(WildernessLair.BOSS_LAIRS.toSet(), LairTrips.ZONES.values.toSet())
        for ((zone, lair) in LairTrips.ZONES) {
            assertTrue(WildernessLairs.ENTRANCES.any { it.lair == lair && it.to == zone.inside }, "$zone")
            assertTrue(zone.inside in zone.area, "$zone")
        }
    }

    @Test
    fun aBotKeepsCoinsForFoodWhenItPays() {
        val enough = LairFee.FEE + LairTrips.RESERVE
        assertNull(LairTrips.entryBlocker(bot(enough), SubZone.VETION_LAIR))
        assertNotNull(LairTrips.entryBlocker(bot(enough - 1), SubZone.VETION_LAIR))
        assertNull(LairTrips.entryBlocker(bot(0), SubZone.SCORPIA_LAIR))
        assertNull(LairTrips.entryBlocker(bot(0).also { it.lairFeePaid = true }, SubZone.VETION_LAIR))
    }

    @Test
    fun aBotStaysAwayForAnHourAfterADeath() {
        val bot = bot(1_000_000)
        died(bot, 59)
        assertNotNull(SubZone.ARTIO_LAIR.entryBlocker(bot))
        died(bot, 61)
        assertNull(SubZone.ARTIO_LAIR.entryBlocker(bot))
    }

    @Test
    fun noBotGoesToALairWithoutItsBoss() {
        WildernessLair.allOpen = false
        val closed = LairTrips.ZONES.filterValues { !it.isOpen }.keys
        assertTrue(closed.all { LairTrips.entryBlocker(bot(1_000_000), it) != null })
    }

    @Test
    fun onlyABotOnItsWayThereGoesIn() {
        val bot = bot(1_000_000)
        `when`(bot.scriptStack.scripts).thenReturn(emptyList())
        assertFalse(LairTrips.mayEnter(bot, WildernessLair.VETION))

        val trip = mock(NpcCombatScript::class.java)
        `when`(trip.originalZones).thenReturn(listOf(SubZone.VETION_LAIR))
        `when`(bot.scriptStack.scripts).thenReturn(listOf(trip))
        assertTrue(LairTrips.mayEnter(bot, WildernessLair.VETION))
        assertFalse(LairTrips.mayEnter(bot, WildernessLair.CALLISTO))
    }

    /** The gear of a bot that wields the first of [worn], with the others in the slots of armour. */
    private fun gear(worn: List<Int>): Array<Int?> = arrayOfNulls<Int>(14).also {
        it[Equipment.WEAPON] = worn[0]
        listOf(Equipment.AMULET, Equipment.HEAD, Equipment.CHEST, Equipment.LEGS).zip(worn.drop(1)) { slot, id -> it[slot] = id }
    }

    @Test
    fun aBotRisksThreeTimesAsMuchForALairAsElsewhere() {
        val outfit = CombatLoadout(gear(listOf(4151, 6585, 4716, 4720, 4722)))
        outfit.gear.filterNotNull().forEach { `when`(world.economy.getPrice(it)).thenReturn(LairTrips.VALUABLE - 1L) }
        // The least wealth, in steps of 10,000 coins, with which a bot goes in this outfit.
        fun least(goes: (Bot) -> Boolean) = (1..1_000).first { goes(bot(it * 10_000)) }
        val elsewhere = least { RevenantTrips.canRisk(it, outfit) }
        val lair = least { LairTrips.outfit(it) { atHome -> outfit.takeIf { atHome.isEmpty() } } != null }
        assertEquals(elsewhere / 3.0, lair.toDouble(), 1.0)
    }

    @Test
    fun aBotLeavesItsWeaponAtHomeLast() {
        val bot = bot(Int.MAX_VALUE)
        // A dragon mace, which is cheaper than all of the armour.
        val worn = listOf(1434, 6585, 4716, 4720, 4722)
        worn.reversed().forEachIndexed { index, id ->
            `when`(world.economy.getPrice(id)).thenReturn(1_000_000L - index * 100_000)
        }
        val seen = ArrayList<Set<Int>>()
        LairTrips.outfit(bot) { atHome ->
            seen += atHome.toSet()
            if (atHome.isEmpty()) CombatLoadout(gear(worn)) else null
        }
        assertEquals(listOf(emptySet(), setOf(6585, 4716)), seen)
    }

    @Test
    fun aBotWearsAtMostThreePiecesWorthKillingFor() {
        val bot = bot(Int.MAX_VALUE)
        val worn = listOf(4151, 6585, 4716, 4720, 4722)
        worn.forEachIndexed { index, id -> `when`(world.economy.getPrice(id)).thenReturn(1_000_000L - index * 100_000) }
        val seen = ArrayList<Set<Int>>()
        LairTrips.outfit(bot) { atHome ->
            seen += atHome.toSet()
            if (atHome.isEmpty()) CombatLoadout(gear(worn)) else null
        }
        assertEquals(listOf(emptySet(), setOf(4720, 4722)), seen)

        died(bot, 120)
        seen.clear()
        LairTrips.outfit(bot) { atHome ->
            seen += atHome.toSet()
            if (atHome.isEmpty()) CombatLoadout(gear(worn)) else null
        }
        assertEquals(worn.drop(1).toSet(), seen.last())
    }

    @Test
    fun aRaidedBotComesBackAfterAWhile() {
        val bot = bot(1_000_000)
        assertTrue(LairTrips.dares(bot, SubZone.VETION_LAIR))
        died(bot, 179)
        assertFalse(LairTrips.dares(bot, SubZone.VETION_LAIR))
        died(bot, 181)
        assertTrue(LairTrips.dares(bot, SubZone.VETION_LAIR))
        assertFalse(LairTrips.dares(bot, SubZone.KBD_LAIR))
    }
}
