package api.bot.webwalk.walk

import api.bot.action.BotActionHandler
import api.bot.script.InventoryProductionFixtures
import api.bot.webwalk.model.BankDefinition
import api.bot.webwalk.model.BankLink
import api.bot.webwalk.model.EdgeType
import api.bot.webwalk.model.FairyRing
import api.bot.webwalk.model.NodeKind
import api.bot.webwalk.model.Requirements
import api.bot.webwalk.model.WebWalkEdge
import api.bot.webwalk.model.WebWalkGraph
import api.bot.webwalk.model.WebWalkNode
import api.bot.webwalk.plan.BankAccess
import api.bot.webwalk.plan.BotCapabilities
import api.bot.webwalk.plan.CapabilitySnapshot
import api.bot.webwalk.plan.StraightLineWalkEstimator
import api.bot.webwalk.plan.WebWalkPlanner
import engine.bot.gear.BotGearSelector
import game.content.fairyRings.FairyRingSite
import game.content.fairyRings.FairyRings
import io.luna.game.model.Entity
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Item
import io.luna.game.model.mob.bot.Bot
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`

/**
 * Checks that a bot gets one Dramen staff, keeps it in its bank, fetches it for a fairy ring and never fights with it.
 *
 * @author cbartram
 */
class DramenStaffTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun definitions() = InventoryProductionFixtures.initializeCombat()

        private const val STAFF = FairyRings.DRAMEN_STAFF
        private const val SCIMITAR = 1323
    }

    private fun bot(weapon: Int? = null): Bot = InventoryProductionFixtures.bot().also { wield(it, weapon) }

    private fun wield(bot: Bot, id: Int?) {
        val item = id?.let { Item(it) }
        `when`(bot.equipment[Equipment.WEAPON]).thenReturn(item)
    }

    @Test
    fun aBotWithoutTheStaffGetsOneInItsBankOnce() {
        val bot = bot()
        DramenStaff.give(bot)
        DramenStaff.give(bot)
        assertEquals(1, bot.bank.computeAmountForId(STAFF))
        assertFalse(bot.inventory.contains(STAFF))
    }

    @Test
    fun aBotThatCarriesTheStaffGetsNoOther() {
        val bot = bot()
        InventoryProductionFixtures.inventory(bot, Item(STAFF))
        DramenStaff.give(bot)
        assertFalse(bot.bank.contains(STAFF))
    }

    @Test
    fun theOldWeaponIsTakenUpAgain() = runBlocking<Unit> {
        val bot = bot(SCIMITAR)
        val handler = mock(BotActionHandler::class.java, RETURNS_DEEP_STUBS)
        `when`(handler.equipment.equip(STAFF)).thenReturn(true)
        `when`(handler.equipment.equip(SCIMITAR)).thenReturn(true)
        assertTrue(DramenStaff.wield(bot, handler))

        wield(bot, STAFF)
        InventoryProductionFixtures.inventory(bot, Item(SCIMITAR))
        assertTrue(DramenStaff.wield(bot, handler))
        assertTrue(DramenStaff.putAway(bot, handler))
        verify(handler.equipment).equip(SCIMITAR)
    }

    @Test
    fun aBotWithoutAWeaponTakesTheStaffOff() = runBlocking<Unit> {
        val bot = bot()
        val handler = mock(BotActionHandler::class.java, RETURNS_DEEP_STUBS)
        DramenStaff.wield(bot, handler)
        wield(bot, STAFF)
        assertTrue(DramenStaff.putAway(bot, handler))
        verify(handler.equipment).unequip(Equipment.WEAPON)
    }

    @Test
    fun aTripThatIsCutShortGivesTheWeaponBack() = runBlocking<Unit> {
        val bot = bot(SCIMITAR)
        DramenStaff.wield(bot, mock(BotActionHandler::class.java, RETURNS_DEEP_STUBS))
        wield(bot, STAFF)
        InventoryProductionFixtures.inventory(bot, Item(SCIMITAR))
        DramenStaff.handBack(bot)
        verify(bot.output).sendInventoryItemClick(2, 0, SCIMITAR)
    }

    @Test
    fun theStaffIsNoWeaponToFightWith() {
        assertNull(BotGearSelector.ALL_GEAR_IDS.value[STAFF])
    }

    @Test
    fun aStaffInTheBankOpensTheRingsOnlyForATripThatCountsTheBank() {
        val bot = bot()
        // The conditions of the web read the position of an entity from its field, which a mock leaves empty.
        Entity::class.java.getDeclaredField("position").apply { isAccessible = true }.set(bot, FairyRingSite.DKR.ring)
        InventoryProductionFixtures.bank(bot, Item(STAFF))
        assertTrue(CapabilitySnapshot.FAIRY_RINGS in BotCapabilities.snapshot(bot, bank = BankAccess.ALL).flags)
        assertFalse(CapabilitySnapshot.FAIRY_RINGS in BotCapabilities.snapshot(bot, bank = BankAccess.COINS).flags)
        assertFalse(CapabilitySnapshot.FAIRY_RINGS in BotCapabilities.snapshot(bot).flags)
    }

    @Test
    fun aBotGoesByItsBankToFetchTheStaffForARing() {
        val town = FairyRingSite.DKR.ring.translate(10, 0)
        val hunter = FairyRingSite.AKQ.ring.translate(10, 0)
        val rings = listOf(FairyRingSite.DKR, FairyRingSite.AKQ).map {
            FairyRing(it.code, it.code, it.ring, it.code, Requirements(flags = setOf(CapabilitySnapshot.FAIRY_RINGS)))
        }
        val bank = BankDefinition("town", town.translate(0, 1), town, listOf(BankLink("town", 0)))
        val graph = WebWalkGraph(
            listOf(WebWalkNode("town", town, NodeKind.WAYPOINT), WebWalkNode("hunter", hunter, NodeKind.WAYPOINT)) +
                rings.map { WebWalkNode(it.nodeId, it.position, NodeKind.FAIRY_RING) },
            listOf(WebWalkEdge("town", "DKR", EdgeType.WALK, 10), WebWalkEdge("hunter", "AKQ", EdgeType.WALK, 10)),
            emptyList(), rings, listOf(bank))
        val planner = TripPlanner(WebWalkPlanner(graph, StraightLineWalkEstimator), graph.banks)
        val all = CapabilitySnapshot(flags = setOf(CapabilitySnapshot.FAIRY_RINGS))
        val view = BankView(freeSlots = 10, bank = mapOf(STAFF to 1))

        val trip = assertInstanceOf(TripPlan.ViaBank::class.java,
            planner.plan(town, hunter, CapabilitySnapshot(), mapOf(BankAccess.ALL to all), view))
        assertEquals(mapOf(STAFF to 1), trip.withdrawal.associate { it.id to it.amount })

        val carried = all.copy(items = mapOf(STAFF to 1))
        assertInstanceOf(TripPlan.Direct::class.java,
            planner.plan(town, hunter, carried, mapOf(BankAccess.ALL to carried), view))
    }
}
