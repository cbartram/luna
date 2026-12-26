package game.content.fairyRings

import api.bot.script.InventoryProductionFixtures
import game.skill.magic.teleportSpells.TeleportAction
import io.luna.game.model.Position
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Item
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.`object`.GameObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`

/**
 * Checks which code leads where, what a player needs to travel by fairy ring, when the ring refuses, and what is
 * remembered of a trip.
 *
 * @author cbartram
 */
class FairyRingTravelTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun definitions() = InventoryProductionFixtures.initializeCombat()
    }

    private lateinit var bot: Bot
    private var position = FairyRingSite.DKR.ring

    @BeforeEach
    fun player() {
        bot = InventoryProductionFixtures.bot()
        position = FairyRingSite.DKR.ring
        `when`(bot.position).thenAnswer { position }
        `when`(bot.z).thenReturn(0)
        `when`(bot.isAlive).thenReturn(true)
        `when`(bot.controllers.checkTeleport(any())).thenReturn(true)
        doAnswer {
            position = it.getArgument(0)
            null
        }.`when`(bot).move(any())
        doAnswer { bot.actions.submit(it.getArgument(0)) }.`when`(bot).submitAction(any())
        wield(FairyRings.DRAMEN_STAFF)
    }

    private fun wield(id: Int?) {
        val item = id?.let { mock(Item::class.java).also { item -> `when`(item.id).thenReturn(id) } }
        `when`(bot.equipment[Equipment.WEAPON]).thenReturn(item)
    }

    private fun ring(at: Position = position): GameObject = mock(GameObject::class.java).also {
        `when`(it.position).thenReturn(at)
    }

    private fun travel(code: String, ring: GameObject = ring()): TeleportAction? = FairyRings.travel(bot, ring, code)

    private fun arrive() = repeat(6) { bot.actions.process() }

    @Test
    fun everyCodeLeadsToItsRing() {
        for (site in FairyRingSite.entries) {
            assertTrue(Regex("[A-D][I-L][P-S]").matches(site.code), site.code)
            assertEquals(site, FairyRingSite.of(site.code))
            assertEquals(site, FairyRingSite.at(site.ring))
        }
        assertEquals(FairyRingSite.entries.size, FairyRingSite.entries.map { it.ring }.distinct().size)
        assertEquals(Position(2319, 3619), FairyRingSite.of("AKQ")!!.ring)
        assertEquals(Position(2412, 4434), FairyRingSite.ZANARIS.ring)
        assertNull(FairyRingSite.of("AIR"))
    }

    @Test
    fun theTripEndsOnTheRingAndIsRemembered() {
        assertNotNull(travel("AKQ"))
        arrive()
        assertEquals(FairyRingSite.AKQ.ring, position)
        assertEquals(FairyRingSite.AKQ, FairyRings.lastDestination(bot))

        assertNotNull(travel("BKR"))
        arrive()
        position = FairyRingSite.BKR.ring
        assertNotNull(travel("AKQ"))
        arrive()
        assertEquals(listOf(FairyRingSite.AKQ, FairyRingSite.BKR), FairyRings.visited(bot))
    }

    @Test
    fun theWayToZanarisWithoutDiallingKeepsTheLastDestination() {
        travel("AKQ")
        arrive()
        FairyRings.travel(bot, ring(), FairyRingSite.ZANARIS.code, dialled = false)
        arrive()
        assertEquals(FairyRingSite.ZANARIS.ring, position)
        assertEquals(FairyRingSite.AKQ, FairyRings.lastDestination(bot))
    }

    @Test
    fun aSecondClickDuringTheTripDoesNothing() {
        assertNotNull(travel("AKQ"))
        `when`(bot.isLocked).thenReturn(true)
        assertNull(travel("BKR", ring(FairyRingSite.DKR.ring)))
        arrive()
        verify(bot).move(FairyRingSite.AKQ.ring)
        verify(bot, never()).move(FairyRingSite.BKR.ring)
    }

    @Test
    fun theStaffIsNeeded() {
        wield(null)
        assertNull(travel("AKQ"))
        wield(1381)
        assertNull(travel("BKS"))
        arrive()
        verify(bot, org.mockito.Mockito.times(2)).sendMessage(FairyRings.NO_STAFF_MESSAGE)
        verify(bot, never()).move(any())
    }

    @Test
    fun zanarisIsOpenWithoutTheStaffFromARingThatCannotBeLeftOnFoot() {
        wield(null)
        position = FairyRingSite.BJS.ring
        assertNull(travel("AKQ"))
        assertNotNull(travel(FairyRingSite.ZANARIS.code))
        arrive()
        assertEquals(FairyRingSite.ZANARIS.ring, position)
    }

    @Test
    fun aCodeWithoutAPlaceOrForThisRingGoesNowhere() {
        assertNull(travel("AIR"))
        assertNull(travel("DKR"))
        verify(bot, org.mockito.Mockito.times(2)).sendMessage(FairyRings.HARDLY_MOVED_MESSAGE)
        assertNull(FairyRings.lastDestination(bot))
    }

    @Test
    fun teleportRestrictionsHold() {
        `when`(bot.status.isTeleBlocked()).thenReturn(true)
        assertNull(travel("AKQ"))
        verify(bot).sendMessage("A magical force stops you from teleporting.")
        `when`(bot.status.isTeleBlocked()).thenReturn(false)
        `when`(bot.controllers.checkTeleport(any())).thenReturn(false)
        assertNull(travel("AKQ"))
        arrive()
        verify(bot, never()).move(any())
    }

    @Test
    fun theWildernessLimitIsThatOfTheOtherTeleports() {
        assertEquals(TeleportAction.MAX_WILDERNESS_LEVEL, travel("AKQ")!!.maxWildernessLevel)
    }

    @Test
    fun aPlayerFarFromTheRingOrDeadStays() {
        assertNull(travel("AKQ", ring(position.translate(5, 0))))
        `when`(bot.isAlive).thenReturn(false)
        assertNull(travel("AKQ"))
        arrive()
        verify(bot, never()).move(any())
    }

    @Test
    fun theMarketRingLeadsToAlKharidWithoutAStaff() {
        wield(null)
        FairyRings.leaveByMarketRing(bot, ring())
        arrive()
        assertEquals(FairyRingSite.MARKET_EXIT, position)
        assertNull(FairyRings.lastDestination(bot))
    }
}
