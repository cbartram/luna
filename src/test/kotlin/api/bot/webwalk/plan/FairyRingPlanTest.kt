package api.bot.webwalk.plan

import api.bot.script.InventoryProductionFixtures
import api.bot.webwalk.model.EdgeType
import api.bot.webwalk.model.FairyRing
import api.bot.webwalk.model.NodeKind
import api.bot.webwalk.model.Requirements
import api.bot.webwalk.model.WebWalkEdge
import api.bot.webwalk.model.WebWalkGraph
import api.bot.webwalk.model.WebWalkNode
import api.bot.webwalk.walk.FairyRingTravel
import game.content.biohazard.Biohazard
import game.content.fairyRings.FairyRingSite
import game.content.fairyRings.FairyRings
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Item
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`

/**
 * Checks that only bots with a Dramen staff plan trips by fairy ring, there and back.
 *
 * @author cbartram
 */
class FairyRingPlanTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun definitions() = InventoryProductionFixtures.initializeCombat()
    }

    private val town = FairyRingSite.DKR.ring.translate(10, 0)
    private val hunter = FairyRingSite.AKQ.ring.translate(10, 0)

    private val planner = run {
        val rings = listOf(FairyRingSite.DKR, FairyRingSite.AKQ).map {
            FairyRing(it.code, it.code, it.ring, it.code, Requirements(flags = setOf(CapabilitySnapshot.FAIRY_RINGS)))
        }
        WebWalkPlanner(WebWalkGraph(
            listOf(WebWalkNode("town", town, NodeKind.WAYPOINT), WebWalkNode("hunter", hunter, NodeKind.WAYPOINT)) +
                rings.map { WebWalkNode(it.nodeId, it.position, NodeKind.FAIRY_RING) },
            listOf(WebWalkEdge("town", "DKR", EdgeType.WALK, 10), WebWalkEdge("hunter", "AKQ", EdgeType.WALK, 10)),
            emptyList(), rings, emptyList()), StraightLineWalkEstimator)
    }

    private val staff = CapabilitySnapshot(flags = setOf(CapabilitySnapshot.FAIRY_RINGS))

    @Test
    fun aBotWithTheStaffGoesThereAndBack() {
        for ((from, to, code) in listOf(Triple(town, hunter, "AKQ"), Triple(hunter, town, "DKR"))) {
            val legs = planner.plan(from, to, staff)!!.legs
            assertEquals(listOf(EdgeType.WALK, EdgeType.FAIRY_RING, EdgeType.WALK), legs.map { it.type })
            assertEquals(code, legs[1].fairyRing?.code)
        }
    }

    @Test
    fun aBotWithoutDoesNot() {
        val legs = planner.plan(town, hunter, CapabilitySnapshot())?.legs.orEmpty()
        assertTrue(legs.none { it.type == EdgeType.FAIRY_RING })
    }

    @Test
    fun theStaffIsWhatTheFlagAsksFor() {
        val bot = InventoryProductionFixtures.bot()
        `when`(bot.equipment[Equipment.WEAPON]).thenReturn(null)
        assertFalse(FairyRingTravel.ready(bot))
        InventoryProductionFixtures.inventory(bot, Item(FairyRings.DRAMEN_STAFF))
        assertTrue(FairyRingTravel.ready(bot))
        assertTrue(CapabilitySnapshot.FAIRY_RINGS in BotConditions.flags)
    }

    @Test
    fun aBotLeavesTheRingsAloneWhenATeleportWouldFailOrCostItAnItem() {
        val bot = InventoryProductionFixtures.bot()
        `when`(bot.equipment[Equipment.WEAPON]).thenReturn(null)
        InventoryProductionFixtures.inventory(bot, Item(FairyRings.DRAMEN_STAFF))
        `when`(bot.status.isTeleBlocked()).thenReturn(true)
        assertFalse(FairyRingTravel.ready(bot))
        `when`(bot.status.isTeleBlocked()).thenReturn(false)
        InventoryProductionFixtures.inventory(bot, Item(Biohazard.SAMPLE))
        assertFalse(FairyRingTravel.ready(bot))
    }
}
