package game.bot.scripts

import api.bot.action.BotActionHandler
import api.bot.action.BotInteractionActionHandler
import api.bot.script.InventoryProductionFixtures
import api.predef.world
import game.content.randomEvents.RandomEventEncounter
import game.content.randomEvents.RandomEvents
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.bot.Bot
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

/**
 * Tests how bots answer random event visitors that they can't get to.
 *
 * @author cbartram
 */
class RandomEventReflexTest {

    companion object {

        private val TILE = Position(2657, 2640)

        @JvmStatic
        @BeforeAll
        fun load() = InventoryProductionFixtures.initialize()

        @Suppress("UNCHECKED_CAST")
        private val encounters = RandomEvents::class.java.getDeclaredField("encounters").apply { isAccessible = true }
            .get(RandomEvents) as MutableMap<Player, RandomEventEncounter>
    }

    private lateinit var bot: Bot
    private lateinit var reflex: RandomEventReflexScript
    private var tick = 0L
    private var clicks = 0
    private var beside = false

    /** Whether each click, counted from one, works. */
    private var works: (Int) -> Boolean = { false }

    @BeforeEach
    fun prepare() {
        bot = InventoryProductionFixtures.bot()
        val interactions = mock(BotInteractionActionHandler::class.java) { call ->
            if (!call.method.name.startsWith("interactLocally")) null else {
                works(++clicks)
            }
        }
        val handler = mock(BotActionHandler::class.java)
        `when`(handler.interactions).thenReturn(interactions)
        `when`(bot.actionHandler).thenReturn(handler)
        `when`(bot.position).thenReturn(TILE)
        `when`(bot.isAlive).thenReturn(true)
        `when`(bot.overlays.hasWindow()).thenReturn(false)
        `when`(bot.combat.inCombat()).thenReturn(false)
        `when`(bot.personality.dexterity).thenReturn(1.0)
        `when`(bot.personality.intelligence).thenReturn(1.0)
        `when`(world.currentTick).thenAnswer { tick }
        `when`(world.collisionManager.reached(any(), any(), any())).thenAnswer { beside }
        meet()
        reflex = RandomEventReflexScript(bot)
    }

    @AfterEach
    fun restoreWorld() {
        encounters.remove(bot)
        `when`(world.currentTick).thenReturn(0L)
        `when`(world.collisionManager.reached(any(), any(), any())).thenReturn(false)
    }

    private fun meet() {
        val visitor = mock(Npc::class.java)
        `when`(visitor.state).thenReturn(EntityState.ACTIVE)
        `when`(visitor.position).thenReturn(TILE.translate(2, 0))
        val encounter = mock(RandomEventEncounter::class.java)
        `when`(encounter.npc).thenReturn(visitor)
        `when`(encounter.awaitingResponse).thenReturn(true)
        encounters[bot] = encounter
    }

    /** Lets a number of ticks pass, in which the reflex runs whenever it wants to. */
    private fun live(ticks: Int) = repeat(ticks) {
        tick++
        if (reflex.shouldReact()) runBlocking { reflex.run() }
    }

    @Test
    fun `a visitor out of reach is left alone for a while`() {
        live(20)
        assertEquals(RandomEventReflexScript.MISSED_CLICKS, clicks)
        assertFalse(reflex.shouldReact())
    }

    @Test
    fun `the bot tries again after the break`() {
        live(20)
        live(RandomEventReflexScript.BREAK_TICKS.toInt())
        assertTrue(clicks > RandomEventReflexScript.MISSED_CLICKS)
        assertTrue(clicks <= 2 * RandomEventReflexScript.MISSED_CLICKS)
    }

    @Test
    fun `a visitor that comes up to the bot ends the break`() {
        live(20)
        beside = true
        assertTrue(reflex.shouldReact())
    }

    @Test
    fun `a click that works starts the count again`() {
        works = { it % RandomEventReflexScript.MISSED_CLICKS == 0 }
        live(30)
        assertTrue(clicks > 2 * RandomEventReflexScript.MISSED_CLICKS)
    }

    @Test
    fun `another visitor gets an answer at once`() {
        live(20)
        val before = clicks
        meet()
        live(10)
        assertTrue(clicks > before)
    }
}
