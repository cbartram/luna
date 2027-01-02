package game.bot.scripts.skills

import api.bot.action.BotActionHandler
import api.bot.action.BotInteractionActionHandler
import api.bot.script.InventoryProductionFixtures
import api.bot.webwalk.TestCache
import api.bot.webwalk.model.WebWalkGraph
import api.bot.webwalk.plan.CapabilitySnapshot
import api.bot.webwalk.plan.PathfinderWalkEstimator
import api.bot.webwalk.plan.WebWalkPlanner
import api.bot.zone.SubZone
import api.predef.world
import engine.spawn.NewerMap
import game.bot.scripts.skills.FarmingBotScript.Companion.nearestTile
import game.skill.farming.AddedPatches
import game.skill.farming.allotment.AllotmentPatchLocation
import io.luna.game.model.Position
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.`object`.GameObject
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.RETURNS_DEFAULTS
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

/**
 * Checks which tile of a patch farming bots click. The middle of an allotment, and its edge behind bushes, can't be
 * walked up to.
 *
 * @author cbartram
 */
class FarmingTileReachTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun fixtures() = InventoryProductionFixtures.initialize()
    }

    private val farm = SubZone.PRIFDDINAS_FARM

    /**
     * Creates a bot at [position], for which [hasWay] answers whether a way leads from a tile to one of some others.
     */
    private fun bot(position: Position, hasWay: (Position, Collection<Position>) -> Boolean?): Bot {
        val bot = InventoryProductionFixtures.bot()
        lateinit var interactions: BotInteractionActionHandler
        val handler = mock(BotActionHandler::class.java) { call ->
            when {
                call.method.name.startsWith("hasWay") -> hasWay(call.getArgument(0), call.getArgument(1))
                call.method.name == "getInteractions" -> interactions
                else -> RETURNS_DEFAULTS.answer(call)
            }
        }
        interactions = BotInteractionActionHandler(bot, handler)
        `when`(bot.actionHandler).thenReturn(handler)
        `when`(bot.position).thenReturn(position)
        return bot
    }

    private fun tile(position: Position): GameObject = mock(GameObject::class.java).also {
        `when`(it.position).thenReturn(position)
    }

    @Test
    fun botsPassOverTheTilesOfPrifddinasBehindTheBushes() = runBlocking<Unit> {
        TestCache.require377()
        val map = NewerMap(setOf(34 to 51, 35 to 51, 34 to 52, 35 to 52))
        val collision = map.world.collisionManager
        val before = world.collisionManager
        `when`(world.collisionManager).thenReturn(collision)
        try {
            val planner = WebWalkPlanner(WebWalkGraph.EMPTY, PathfinderWalkEstimator(collision))
            val site = AddedPatches.SITES.first { it.location == AllotmentPatchLocation.PRIFDDINAS_NORTH }
            val ground = site.scenery.map { it.position }.toSet()
            val tiles = map.placedObjects.filter { it.position in ground && it.id == site.scenery[0].id }
            assertEquals(16, tiles.size)

            // North west of the patch, where the corner behind the bushes is the nearest
            val bot = bot(Position(2262, 3354)) { from, to ->
                planner.planToNearest(from, to, CapabilitySnapshot(), refine = false) != null
            }
            val left = tiles.toMutableList()
            val order = generateSequence { runBlocking { nearestTile(bot, left, farm) }?.also(left::remove) }
                .map { it.position }.toList()
            val closed = setOf(Position(2264, 3350), Position(2264, 3351), Position(2264, 3352), Position(2265, 3351),
                               Position(2265, 3352), Position(2266, 3352))
            assertEquals(closed, order.takeLast(closed.size).toSet())
        } finally {
            `when`(world.collisionManager).thenReturn(before)
        }
    }

    @Test
    fun theNearestTileIsTriedWhileNoWayIsKnown() = runBlocking<Unit> {
        val tiles = listOf(tile(Position(1000, 1005)), tile(Position(1000, 1002)))
        assertEquals(tiles[1], nearestTile(bot(Position(1000, 1000)) { _, _ -> null }, tiles, farm))
        assertEquals(tiles[1], nearestTile(bot(Position(1000, 1000)) { _, _ -> false }, tiles, farm))
        assertEquals(null, nearestTile(bot(Position(1000, 1000)) { _, _ -> null }, emptyList(), farm))
    }
}
