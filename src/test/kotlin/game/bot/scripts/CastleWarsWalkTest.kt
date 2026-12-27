package game.bot.scripts

import api.bot.script.InventoryProductionFixtures
import api.bot.webwalk.TestCache
import api.predef.world
import engine.spawn.NewerMap
import io.luna.game.model.Position
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.movement.NavigationResult
import io.luna.game.task.Task
import io.luna.game.task.TaskState
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyBoolean
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.doNothing
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import java.util.concurrent.CompletableFuture

/**
 * Tests how bots walk inside the arena of Castle Wars, where they often head for something that stands on its tile.
 *
 * @author cbartram
 */
class CastleWarsWalkTest {

    companion object {

        private val CATAPULT = Position(2384, 3117)
        private val BESIDE = Position(2384, 3115)
        private val CELLAR_DOOR = Position(2381, 3121)

        @JvmStatic
        @BeforeAll
        fun load() = InventoryProductionFixtures.initialize()
    }

    private lateinit var bot: Bot

    @BeforeEach
    fun prepare() {
        bot = InventoryProductionFixtures.bot()
        val run = Task::class.java.getDeclaredMethod("runTask").apply { isAccessible = true }
        doAnswer { call ->
            val task = call.getArgument<Task>(0)
            var ticks = 0
            while (ticks++ < 25 && task.state != TaskState.CANCELLED) run.invoke(task)
            null
        }.`when`(world).schedule(any(Task::class.java))
    }

    /** All test classes share the world, so it must not go on running tasks at once. */
    @AfterEach
    fun restoreWorld() {
        doNothing().`when`(world).schedule(any(Task::class.java))
        `when`(world.collisionManager.isBlocked(any(), anyBoolean())).thenReturn(false)
    }

    /** Walks from one tile toward another, on a map where the local pathfinder gets as far as [end]. */
    private fun walk(from: Position, to: Position, end: Position, blocked: Boolean): Boolean {
        `when`(bot.position).thenReturn(from)
        `when`(world.collisionManager.isBlocked(to, false)).thenReturn(blocked)
        `when`(bot.navigator.navigate(to, true)).thenAnswer {
            `when`(bot.position).thenReturn(end)
            val result = if (end == to) NavigationResult.REACHED else NavigationResult.DIDNT_REACH
            CompletableFuture.completedFuture(result)
        }
        return runBlocking { CastleWarsBotScript(bot).walkToward(to) }
    }

    @Test
    fun `catapults and tables stand on the tiles that bots head for`() {
        TestCache.require377()
        val map = NewerMap(setOf(2384 / 64 to 3117 / 64))
        for ((x, y) in listOf(2384 to 3117, 2413 to 3088, 2429 to 3074, 2370 to 3133)) {
            assertNotEquals(0, map.flags(x, y, 0) and 0x100, "$x, $y")
        }
    }

    @Test
    fun `the tile beside a catapult is close enough`() =
        assertTrue(walk(Position(2368, 3130), CATAPULT, BESIDE, blocked = true))

    @Test
    fun `behind a shut door is not there`() =
        assertFalse(walk(Position(2368, 3130), CATAPULT, CELLAR_DOOR, blocked = true))

    @Test
    fun `beside a free tile is not there`() =
        assertFalse(walk(Position(2368, 3130), CATAPULT, BESIDE, blocked = false))

    @Test
    fun `a free tile is walked onto`() =
        assertTrue(walk(Position(2368, 3130), Position(2400, 3104), Position(2400, 3104), blocked = false))

    @Test
    fun `a bot that is there stays`() {
        assertTrue(walk(CATAPULT, CATAPULT, CATAPULT, blocked = false))
        verify(bot.navigator, never()).navigate(CATAPULT, true)
    }
}
