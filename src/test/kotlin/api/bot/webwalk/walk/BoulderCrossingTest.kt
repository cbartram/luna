package api.bot.webwalk.walk

import api.bot.action.BotActionHandler
import api.bot.action.BotInteractionActionHandler
import api.bot.script.InventoryProductionFixtures
import api.bot.webwalk.generate.BoulderRouteGenerator
import api.bot.webwalk.generate.GenerationReport
import api.bot.webwalk.model.EdgeAction
import api.bot.webwalk.model.EdgeType
import api.bot.webwalk.plan.PlanLeg
import api.bot.webwalk.walk.crossing.BoulderCrossing
import api.predef.world
import game.content.wildernessGodWars.WildernessGodWars
import io.luna.game.model.Position
import io.luna.game.model.World
import io.luna.game.model.mob.MobList
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.controller.PlayerController
import io.luna.game.model.mob.movement.NavigationResult
import io.luna.game.model.path.route.RoutePathfinder
import io.luna.game.task.Task
import io.luna.game.task.TaskState
import io.luna.util.parser.impl.ImportedNpcs
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyBoolean
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.doNothing
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.util.concurrent.CompletableFuture

/**
 * Checks that bots get past the boulder of the Wilderness God Wars Dungeon, and only strong ones plan to.
 *
 * @author cbartram
 */
class BoulderCrossingTest {

    companion object {

        private val EAST = WildernessGodWars.BOULDER_EAST
        private val WEST = WildernessGodWars.BOULDER_WEST

        @JvmStatic
        @BeforeAll
        fun load() = InventoryProductionFixtures.initialize()
    }

    private lateinit var bot: Bot

    /** What the boulder does with each click in turn. */
    private val clicks = ArrayDeque<() -> Unit>()
    private var clicked = 0

    @BeforeEach
    fun prepare() {
        bot = InventoryProductionFixtures.bot()
        `when`(bot.overlays.hasWindow()).thenReturn(false)
        val controllers = bot.controllers
        val ordinary = PlayerController(bot)
        doAnswer { ordinary }.`when`(controllers).primary
        `when`(bot.navigator.navigate(any(Position::class.java), any<RoutePathfinder>(), anyBoolean())).thenAnswer {
            `when`(bot.position).thenReturn(it.getArgument(0))
            CompletableFuture.completedFuture(NavigationResult.REACHED)
        }
        val run = Task::class.java.getDeclaredMethod("runTask").apply { isAccessible = true }
        doAnswer { call ->
            val task = call.getArgument<Task>(0)
            var ticks = 0
            while (ticks++ < 25 && task.state != TaskState.CANCELLED) run.invoke(task)
            null
        }.`when`(world).schedule(any(Task::class.java))
    }

    /** All test classes share the world, so it must not go on running tasks at once or finding the boulder. */
    @AfterEach
    fun restoreWorld() {
        doNothing().`when`(world).schedule(any(Task::class.java))
        `when`(world.locator.findNpcs(any(), anyInt(), anyBoolean(), any())).thenReturn(emptySet())
    }

    private val boulder = ImportedNpcs.npc(WildernessGodWars.BOULDER)

    private fun npc(id: Int): Npc {
        val npc = mock(Npc::class.java)
        `when`(npc.id).thenReturn(id)
        `when`(npc.position).thenReturn(Position(3053, 10165, 3))
        `when`(npc.basePosition).thenReturn(Position(3053, 10165, 3))
        return npc
    }

    private fun gather(report: GenerationReport, vararg found: Npc, canLand: (Position) -> Boolean = { true }) = run {
        val npcs = mock(MobList::class.java)
        `when`(npcs.iterator()).thenAnswer { found.toMutableList().iterator() }
        val map = mock(World::class.java)
        doAnswer { npcs }.`when`(map).npcs
        BoulderRouteGenerator.gather(report, map, canLand)
    }

    private fun push(from: Position, to: Position): String? {
        val npc = npc(boulder)
        `when`(world.locator.findNpcs(any(), anyInt(), anyBoolean(), any())).thenReturn(setOf(npc))
        val interactions = mock(BotInteractionActionHandler::class.java) { call ->
            if (!call.method.name.startsWith("interactOnLeg")) null else {
                assertEquals(1, call.getArgument<Int>(0))
                clicked++
                clicks.removeFirst().invoke()
                call.getArgument<(Position) -> Boolean>(2).invoke(from)
            }
        }
        val handler = mock(BotActionHandler::class.java)
        `when`(handler.interactions).thenReturn(interactions)
        val leg = PlanLeg(EdgeType.CROSSING, from, to, 4.0, EdgeAction(npcId = boulder))
        return runBlocking { BoulderCrossing.cross(LegContext(bot, handler), leg) }
    }

    @Test
    fun `the boulder opens both ways to the strong`() {
        val report = GenerationReport()
        val ways = gather(report, npc(boulder))
        assertEquals(setOf(EAST to WEST, WEST to EAST), ways.map { it.from to it.to }.toSet())
        assertTrue(ways.all { it.bidirectional == false && it.handler == BoulderCrossing.ID && it.npcId == boulder })
        assertTrue(ways.all { it.requirements.skills == mapOf(Skill.STRENGTH to WildernessGodWars.STRENGTH_LEVEL) })
        assertTrue(report.skipped.isEmpty())
    }

    @Test
    fun `a missing boulder or blocked side is reported`() {
        val report = GenerationReport()
        assertTrue(gather(report).isEmpty())
        assertTrue(gather(report, npc(boulder)) { it != WEST }.isEmpty())
        assertEquals(2, report.skipped.size)
    }

    @Test
    fun `a bot moves it from either side`() {
        for ((from, to) in listOf(EAST to WEST, WEST to EAST)) {
            `when`(bot.position).thenReturn(from)
            clicks += { `when`(bot.position).thenReturn(to) }
            assertNull(push(from, to))
        }
        assertEquals(2, clicked)
    }

    @Test
    fun `a boulder that stays is a failure`() {
        `when`(bot.position).thenReturn(EAST)
        repeat(LegContext.STROLLING_CLICKS) { clicks += { } }
        assertNotNull(push(EAST, WEST))
    }
}
