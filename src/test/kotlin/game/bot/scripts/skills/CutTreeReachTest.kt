package game.bot.scripts.skills

import api.bot.action.BotActionHandler
import api.bot.action.BotInteractionActionHandler
import api.bot.script.InventoryProductionFixtures
import api.bot.script.ZonedBotScript
import api.bot.webwalk.TestCache
import api.bot.webwalk.model.WebWalkGraph
import api.bot.webwalk.plan.CapabilitySnapshot
import api.bot.webwalk.plan.PathfinderWalkEstimator
import api.bot.webwalk.plan.WebWalkPlanner
import api.bot.zone.SubZone
import api.predef.world
import engine.spawn.NewerMap
import game.skill.woodcutting.cutTree.Tree
import game.skill.woodcutting.cutTree.TreeStump
import io.luna.game.model.Position
import io.luna.game.model.`object`.GameObject
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.Mockito.RETURNS_DEFAULTS
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import kotlin.time.Duration.Companion.minutes

/**
 * Checks on the real map which trees north of Catherby the woodcutting bots choose from.
 *
 * @author cbartram
 */
class CutTreeReachTest {

    private val zone = SubZone.NORTH_CATHERBY_TREES
    private val trees = setOf(Tree.NORMAL, Tree.OAK)

    /**
     * How many times a script asked for the way to a tree.
     */
    private var asked = 0

    /**
     * Creates the script of a new bot, for which [hasWay] answers whether a way leads from a tile to one of some others.
     */
    private fun script(hasWay: (Position, Collection<Position>) -> Boolean?): CutTreeBotScript {
        val bot = InventoryProductionFixtures.bot()
        lateinit var interactions: BotInteractionActionHandler
        val handler = mock(BotActionHandler::class.java) { call ->
            when {
                call.method.name.startsWith("hasWay") -> {
                    asked++
                    hasWay(call.getArgument(0), call.getArgument(1))
                }
                call.method.name == "getInteractions" -> interactions
                else -> RETURNS_DEFAULTS.answer(call)
            }
        }
        interactions = BotInteractionActionHandler(bot, handler)
        `when`(bot.actionHandler).thenReturn(handler)
        val script = CutTreeBotScript(bot, trees, 10.minutes, mutableListOf(zone))
        ZonedBotScript::class.java.getDeclaredField("activeZone").apply { isAccessible = true }.set(script, zone)
        return script
    }

    @Test
    fun skipsOnlyTheTreeThatNoWayLeadsTo() = runBlocking<Unit> {
        TestCache.require377()
        InventoryProductionFixtures.initialize()
        val map = NewerMap(setOf(43 to 53, 43 to 54))
        val collision = map.world.collisionManager
        val before = world.collisionManager
        `when`(world.collisionManager).thenReturn(collision)
        try {
            val planner = WebWalkPlanner(WebWalkGraph.EMPTY, PathfinderWalkEstimator(collision))
            val ids = trees.flatMap { TreeStump.ALIVE_TREE_MAP[it] }.toSet()
            val found = map.placedObjects.filter { it.id in ids && it.position in zone.area }
            assertTrue(found.size > 50, "only ${found.size} trees")

            val closed = listOf(Position(2796, 3444))
            val hasWay = { from: Position, to: Collection<Position> ->
                planner.planToNearest(from, to, CapabilitySnapshot(), refine = false) != null
            }
            val first = script(hasWay)
            assertEquals(closed, found.filterNot { first.onAssignFocus(it) }.map { it.position })

            assertTrue(asked > 0)

            // Another bot is told what the first one found out.
            val questions = asked
            val second = script(hasWay)
            assertEquals(closed, found.filterNot { second.onAssignFocus(it) }.map { it.position })
            assertEquals(questions, asked)
        } finally {
            `when`(world.collisionManager).thenReturn(before)
        }
    }

    @Test
    fun triesATreeWhileTheWayIsNotKnownAndAsksAgain() = runBlocking<Unit> {
        InventoryProductionFixtures.initialize()
        val tree = mock(GameObject::class.java)
        `when`(tree.position).thenReturn(Position(2700, 3400))
        val answers = ArrayDeque(listOf(null, false))
        val script = script { _, _ -> answers.removeFirst() }
        assertTrue(script.onAssignFocus(tree))
        assertFalse(script.onAssignFocus(tree))
        assertEquals(2, asked)
    }
}
