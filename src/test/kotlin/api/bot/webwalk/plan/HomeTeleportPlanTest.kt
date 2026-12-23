package api.bot.webwalk.plan

import api.bot.action.BotHomeTeleport
import api.bot.script.InventoryProductionFixtures
import api.bot.webwalk.model.EdgeType
import api.bot.webwalk.model.NodeKind
import api.bot.webwalk.model.Requirements
import api.bot.webwalk.model.TeleportDefinition
import api.bot.webwalk.model.TeleportKind
import api.bot.webwalk.model.WebWalkEdge
import api.bot.webwalk.model.WebWalkGraph
import api.bot.webwalk.model.WebWalkNode
import game.item.greegree.GreegreeController
import game.skill.magic.teleportSpells.HomeTeleport
import game.skill.magic.teleportSpells.TeleportAction
import io.luna.game.model.Position
import io.luna.game.model.item.Item
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`

/**
 * Checks when bots teleport home: out of a place without another way out, and on trips that it makes much shorter, but
 * not on short ones, and never while the spell isn't ready.
 *
 * @author cbartram
 */
class HomeTeleportPlanTest {

    companion object {
        private val CAVE = Position(3550, 9700)
        private val TOWN = Position(3222, 3230)
        private val NEAR = Position(3100, 3230)
        private val FAR = Position(2600, 3230)

        @JvmStatic
        @BeforeAll
        fun definitions() = InventoryProductionFixtures.initializeCombat()
    }

    private val home = TeleportDefinition(CapabilitySnapshot.HOME_TELEPORT, TeleportKind.HOME, null, null, HomeTeleport.DESTINATION, "t:home", 5,
                                          Requirements(maxWilderness = TeleportAction.MAX_WILDERNESS_LEVEL))

    /**
     * A town by the landing place, a near and a far village on the road to it, and a cave that nothing leads out of.
     */
    private val planner = run {
        fun node(id: String, position: Position, kind: NodeKind = NodeKind.WAYPOINT) =
            WebWalkNode(id, position, kind, wildernessLevel = 0)
        WebWalkPlanner(WebWalkGraph(
            listOf(node("cave", CAVE), node("town", TOWN), node("near", NEAR), node("far", FAR),
                   node("t:home", HomeTeleport.DESTINATION, NodeKind.TELEPORT_DEST)),
            listOf(WebWalkEdge("t:home", "town", EdgeType.WALK, 6), WebWalkEdge("near", "town", EdgeType.WALK, 61),
                   WebWalkEdge("far", "near", EdgeType.WALK, 250)),
            listOf(home), emptyList(), emptyList()), StraightLineWalkEstimator)
    }

    private fun legs(from: Position, ready: Boolean = true) =
        planner.plan(from, TOWN, CapabilitySnapshot(usableTeleports = if (ready) setOf(home.id) else emptySet()))?.legs

    private fun teleports(from: Position) = legs(from).orEmpty().count { it.teleport?.kind == TeleportKind.HOME }

    @Test
    fun itIsTheWayOutOfAPlaceWithoutOne() {
        assertNull(legs(CAVE, ready = false))
        assertEquals(1, teleports(CAVE))
    }

    @Test
    fun aLongTripIsWorthItAndAShortOneIsNot() {
        assertEquals(1, teleports(FAR))
        assertEquals(0, teleports(NEAR))
        assertTrue(legs(FAR, ready = false)!!.none { it.type == EdgeType.TELEPORT })
    }

    @Test
    fun aBotCanUseItWithoutAnythingUntilItHas() {
        val bot = InventoryProductionFixtures.bot()
        assertEquals(setOf("home"), TeleportAvailability.usable(bot, listOf(home)))
        assertEquals(Spend.NONE, TeleportAvailability.spend(bot, home))
        HomeTeleport.startCooldown(bot)
        assertEquals(emptySet<String>(), TeleportAvailability.usable(bot, listOf(home)))
    }

    @Test
    fun aBotDoesNotBreakItsRumOrCastWhereItCannot() {
        val carrying = InventoryProductionFixtures.bot()
        InventoryProductionFixtures.inventory(carrying, Item(TeleportAction.KARAMJAN_RUM))
        assertFalse(BotHomeTeleport.available(carrying))

        val blocked = InventoryProductionFixtures.bot()
        `when`(blocked.status.isTeleBlocked()).thenReturn(true)
        assertFalse(BotHomeTeleport.available(blocked))

        val monkey = InventoryProductionFixtures.bot()
        `when`(monkey.controllers.primary).thenReturn(GreegreeController(monkey))
        assertFalse(BotHomeTeleport.available(monkey))

        val participant = InventoryProductionFixtures.bot()
        `when`(participant.isEventBot).thenReturn(true)
        assertFalse(BotHomeTeleport.available(participant))
    }
}
