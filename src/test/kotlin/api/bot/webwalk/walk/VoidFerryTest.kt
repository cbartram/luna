package api.bot.webwalk.walk

import api.bot.action.BotActionHandler
import api.bot.action.BotInteractionActionHandler
import api.bot.script.InventoryProductionFixtures
import api.bot.webwalk.generate.GenerationReport
import api.bot.webwalk.generate.VoidFerryRouteGenerator
import api.bot.webwalk.model.EdgeAction
import api.bot.webwalk.model.EdgeType
import api.bot.webwalk.plan.PlanLeg
import api.bot.webwalk.walk.crossing.VoidFerryCrossing
import api.predef.world
import game.content.pestControl.PestControl
import io.luna.game.model.Position
import io.luna.game.model.World
import io.luna.game.model.mob.MobList
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.controller.PlayerController
import io.luna.game.model.mob.movement.NavigationResult
import io.luna.game.model.path.route.RoutePathfinder
import io.luna.game.task.Task
import io.luna.game.task.TaskState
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
 * Tests the ferry of the bots between Port Sarim and the Void Knights' outpost.
 *
 * @author cbartram
 */
class VoidFerryTest {

    companion object {

        @JvmStatic
        @BeforeAll
        fun load() = InventoryProductionFixtures.initialize()
    }

    private lateinit var bot: Bot

    /** What the squire does with each click in turn. */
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

    /** All test classes share the world, so it must not go on running tasks at once or finding the squire. */
    @AfterEach
    fun restoreWorld() {
        doNothing().`when`(world).schedule(any(Task::class.java))
        `when`(world.locator.findNpcs(any(), anyInt(), anyBoolean(), any())).thenReturn(emptySet())
    }

    private fun squire(id: Int, position: Position): Npc {
        val npc = mock(Npc::class.java)
        `when`(npc.id).thenReturn(id)
        `when`(npc.position).thenReturn(position)
        `when`(npc.basePosition).thenReturn(position)
        return npc
    }

    private fun gather(report: GenerationReport, vararg squires: Npc, canLand: (Position) -> Boolean = { true }) = run {
        val npcs = mock(MobList::class.java)
        `when`(npcs.iterator()).thenAnswer { squires.toMutableList().iterator() }
        val map = mock(World::class.java)
        doAnswer { npcs }.`when`(map).npcs
        VoidFerryRouteGenerator.gather(report, map, canLand)
    }

    private fun sail(from: Position, to: Position, squire: Int): String? {
        val npc = squire(squire, from)
        `when`(world.locator.findNpcs(any(), anyInt(), anyBoolean(), any())).thenReturn(setOf(npc))
        val interactions = mock(BotInteractionActionHandler::class.java) { call ->
            if (!call.method.name.startsWith("interactOnLeg")) null else {
                assertEquals(2, call.getArgument<Int>(0))
                clicked++
                clicks.removeFirst().invoke()
                call.getArgument<(Position) -> Boolean>(2).invoke(from)
            }
        }
        val handler = mock(BotActionHandler::class.java)
        `when`(handler.interactions).thenReturn(interactions)
        val leg = PlanLeg(EdgeType.CROSSING, from, to, 6.0, EdgeAction(npcId = squire))
        return runBlocking { VoidFerryCrossing.cross(LegContext(bot, handler), leg) }
    }

    @Test
    fun `the ferry leads there and back`() {
        val report = GenerationReport()
        val ferries = gather(report, squire(3801, PestControl.SARIM), squire(3800, PestControl.OUTPOST))
        assertEquals(setOf(PestControl.SARIM to PestControl.OUTPOST, PestControl.OUTPOST to PestControl.SARIM),
                     ferries.map { it.from to it.to }.toSet())
        assertTrue(ferries.all { it.bidirectional == false && it.handler == VoidFerryCrossing.ID && it.npcId != null })
        assertTrue(report.skipped.isEmpty())
    }

    @Test
    fun `a missing squire or shore is reported`() {
        val report = GenerationReport()
        assertEquals(1, gather(report, squire(3801, PestControl.SARIM)).size)
        assertEquals(1, report.skipped.size)
        val both = arrayOf(squire(3801, PestControl.SARIM), squire(3800, PestControl.OUTPOST))
        assertTrue(gather(report, *both) { it != PestControl.OUTPOST }.isEmpty())
    }

    @Test
    fun `a bot sails off the outpost`() {
        `when`(bot.position).thenReturn(Position(2661, 2651))
        clicks += { `when`(bot.position).thenReturn(PestControl.SARIM) }
        assertNull(sail(PestControl.OUTPOST, PestControl.SARIM, 3800))
        assertEquals(1, clicked)
    }

    @Test
    fun `a squire who walked off is clicked again`() {
        `when`(bot.position).thenReturn(PestControl.SARIM)
        clicks += { }
        clicks += { `when`(bot.position).thenReturn(PestControl.OUTPOST) }
        assertNull(sail(PestControl.SARIM, PestControl.OUTPOST, 3801))
        assertEquals(2, clicked)
    }

    @Test
    fun `a ferry that never leaves is a failure`() {
        `when`(bot.position).thenReturn(PestControl.SARIM)
        repeat(LegContext.STROLLING_CLICKS) { clicks += { } }
        assertNotNull(sail(PestControl.SARIM, PestControl.OUTPOST, 3801))
    }
}
