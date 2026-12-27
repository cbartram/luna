package api.bot.webwalk.walk

import api.bot.script.InventoryProductionFixtures
import api.bot.action.BotActionHandler
import api.bot.action.BotInteractionActionHandler
import api.predef.world
import io.luna.game.model.Position
import io.luna.game.model.mob.Npc
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyBoolean
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

/**
 * Tests how a bot on a trip clicks an NPC that strolls around, such as a glider pilot.
 *
 * @author cbartram
 */
class StrollingNpcClickTest {

    companion object {

        private const val PILOT = 1800
        private val LANDING = Position(2549, 2971)

        @JvmStatic
        @BeforeAll
        fun load() = InventoryProductionFixtures.initialize()
    }

    /** What each click in turn reports. */
    private val clicks = ArrayDeque<Boolean>()

    /** The NPC that each click was for. */
    private val clicked = ArrayList<Npc>()

    /** The NPC that each look around finds, the last one again and again. */
    private val seen = ArrayDeque<Npc>()

    private lateinit var context: LegContext

    @BeforeEach
    fun prepare() {
        val interactions = mock(BotInteractionActionHandler::class.java) { call ->
            if (!call.method.name.startsWith("interactOnLeg")) null else {
                clicked += call.getArgument<Npc>(1)
                assertNotNull(call.getArgument<Any>(2), "the click has to know what it is for")
                clicks.removeFirst()
            }
        }
        val handler = mock(BotActionHandler::class.java)
        `when`(handler.interactions).thenReturn(interactions)
        `when`(world.locator.findNpcs(any(), anyInt(), anyBoolean(), any())).thenAnswer {
            val npc = if (seen.size > 1) seen.removeFirst() else seen.firstOrNull()
            setOfNotNull(npc)
        }
        context = LegContext(InventoryProductionFixtures.bot(), handler)
    }

    /** All test classes share the world, so it must not go on finding these NPCs. */
    @AfterEach
    fun restoreWorld() {
        `when`(world.locator.findNpcs(any(), anyInt(), anyBoolean(), any())).thenReturn(emptySet())
    }

    private fun click(done: () -> Boolean = { false }) = runBlocking {
        context.clickStrolling(1, LANDING, PILOT, 12, done)
    }

    @Test
    fun `a pilot that walked off is looked up and clicked again`() {
        val first = mock(Npc::class.java)
        val second = mock(Npc::class.java)
        seen += listOf(first, second)
        clicks += listOf(false, true)
        assertTrue(click())
        assertEquals(listOf(first, second), clicked)
    }

    @Test
    fun `one click is enough if it works`() {
        seen += mock(Npc::class.java)
        clicks += true
        assertTrue(click())
        assertEquals(1, clicked.size)
    }

    @Test
    fun `a click that worked although it was reported as failed is not repeated`() {
        seen += mock(Npc::class.java)
        clicks += false
        assertTrue(click { clicked.isNotEmpty() })
        assertEquals(1, clicked.size)
    }

    @Test
    fun `the bot gives up after a few clicks`() {
        seen += mock(Npc::class.java)
        repeat(LegContext.STROLLING_CLICKS) { clicks += false }
        assertFalse(click())
        assertEquals(LegContext.STROLLING_CLICKS, clicked.size)
    }

    @Test
    fun `nobody to click is a failure`() {
        assertFalse(click())
        assertTrue(clicked.isEmpty())
    }
}
