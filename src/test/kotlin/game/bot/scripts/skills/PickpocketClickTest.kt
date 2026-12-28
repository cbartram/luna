package game.bot.scripts.skills

import api.bot.action.BotActionHandler
import api.bot.action.BotInteractionActionHandler
import api.bot.script.InventoryProductionFixtures
import api.predef.world
import game.skill.thieving.pickpocketNpc.PickpocketAction.Companion.lastPickpocket
import game.skill.thieving.pickpocketNpc.PickpocketAction.Companion.lastPickpocketTick
import game.skill.thieving.pickpocketNpc.ThievingNpcType
import io.luna.game.model.Position
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.bot.Bot
import io.luna.game.task.Task
import io.luna.game.task.TaskState
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.doNothing
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import kotlin.time.Duration.Companion.minutes

/**
 * Tests when a bot counts a click on a pocket as done.
 *
 * @author cbartram
 */
class PickpocketClickTest {

    companion object {

        private val TILE = Position(3081, 3250)

        @JvmStatic
        @BeforeAll
        fun load() = InventoryProductionFixtures.initialize()
    }

    private lateinit var bot: Bot
    private lateinit var script: PickpocketBotScript
    private var tick = 100L
    private var clicks = 0

    /** The tick until which the bot is stunned. */
    private var stunnedUntil = 0L

    /** What the server does with a click. */
    private var serve: () -> Unit = {}

    @BeforeEach
    fun prepare() {
        bot = InventoryProductionFixtures.bot()
        `when`(world.currentTick).thenAnswer { tick }
        val walking = bot.walking
        `when`(walking.isEmpty).thenReturn(true)
        val run = Task::class.java.getDeclaredMethod("runTask").apply { isAccessible = true }
        doAnswer { call ->
            val task = call.getArgument<Task>(0)
            var ticks = 0
            while (ticks++ < 25 && task.state != TaskState.CANCELLED) { tick++; run.invoke(task) }
            null
        }.`when`(world).schedule(any(Task::class.java))
        val status = bot.status
        `when`(status.isStunned()).thenAnswer { tick < stunnedUntil }
        val interactions = mock(BotInteractionActionHandler::class.java) { call ->
            if (!call.method.name.startsWith("interactUntil")) null else {
                clicks++
                val done = call.arguments.filterIsInstance<Function1<Position, Boolean>>().last()
                assertFalse(done.invoke(TILE), "nothing has happened yet")
                tick++
                serve()
                done.invoke(TILE)
            }
        }
        val handler = mock(BotActionHandler::class.java)
        `when`(handler.interactions).thenReturn(interactions)
        `when`(bot.actionHandler).thenReturn(handler)
        script = PickpocketBotScript(bot, setOf(ThievingNpcType.MASTER_FARMER), 30.minutes, mutableListOf())
    }

    /** All test classes share the world, so it must not go on running tasks at once. */
    @AfterEach
    fun restoreWorld() {
        doNothing().`when`(world).schedule(any(Task::class.java))
        `when`(world.currentTick).thenReturn(0L)
    }

    private fun steal() = runBlocking { script.steal(mock(Npc::class.java)) }

    @Test
    fun `the first attempt counts wherever the target goes`() {
        assertEquals(-1, bot.lastPickpocketTick)
        serve = { bot.lastPickpocket.ready(2) }
        assertTrue(steal())
        assertEquals(tick, bot.lastPickpocketTick)
    }

    @Test
    fun `each later attempt counts too`() {
        serve = { bot.lastPickpocket.ready(2) }
        repeat(3) {
            assertTrue(steal())
            tick += 3
        }
        assertEquals(3, clicks)
    }

    @Test
    fun `the bot clicks again only when it may steal again`() {
        serve = { bot.lastPickpocket.ready(2) }
        assertTrue(steal())
        val last = bot.lastPickpocketTick
        serve = { assertTrue(bot.lastPickpocket.ready(2), "too early") }
        assertTrue(steal())
        assertTrue(bot.lastPickpocketTick >= last + 2)
        assertEquals(2, clicks)
    }

    @Test
    fun `a stun that lands right after the click ends the wait`() {
        serve = { stunnedUntil = tick + 8 }
        assertTrue(steal())
        assertEquals(-1, bot.lastPickpocketTick)
        serve = { assertTrue(tick >= stunnedUntil); bot.lastPickpocket.ready(2) }
        assertTrue(steal())
        assertEquals(2, clicks)
    }

    @Test
    fun `a lost click ends the wait after a few ticks`() {
        serve = { tick += PickpocketBotScript.LOST_CLICK_TICKS }
        assertTrue(steal())
        assertEquals(-1, bot.lastPickpocketTick)
    }

    @Test
    fun `a bot on its way to the target keeps waiting`() {
        val walking = bot.walking
        `when`(walking.isEmpty).thenReturn(false)
        serve = { tick += 3 * PickpocketBotScript.LOST_CLICK_TICKS }
        assertFalse(steal())
    }

    @Test
    fun `a click without an attempt does not count`() {
        assertFalse(steal())
    }

    @Test
    fun `a stunned bot clicks when the stun is over`() {
        stunnedUntil = tick + 8
        serve = { assertTrue(tick >= stunnedUntil); bot.lastPickpocket.ready(2) }
        assertTrue(steal())
        assertEquals(1, clicks)
    }
}
