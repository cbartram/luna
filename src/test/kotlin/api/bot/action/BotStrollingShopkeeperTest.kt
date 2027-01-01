package api.bot.action

import api.bot.webwalk.walk.WebWalkFailure
import api.bot.webwalk.walk.WebWalkResult
import api.predef.world
import io.luna.LunaContext
import io.luna.game.model.EntityState
import io.luna.game.model.Locatable
import io.luna.game.model.Position
import io.luna.game.model.collision.CollisionFlag
import io.luna.game.model.collision.CollisionView
import io.luna.game.model.def.NpcCombatDefinition
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.interact.InteractionPolicy
import io.luna.game.plugin.PluginBootstrap
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Answers.RETURNS_DEEP_STUBS
import org.mockito.Mockito.anyCollection
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.mockito.Mockito.any
import org.mockito.Mockito.eq
import kotlin.time.Duration.Companion.seconds

/**
 * The approach to a shopkeeper who steps away during every walk.
 *
 * @author cbartram
 */
internal class BotStrollingShopkeeperTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun bindings() {
            PluginBootstrap::class.java.getDeclaredMethod("setBindings", LunaContext::class.java)
                .apply { isAccessible = true }.invoke(null, mock(LunaContext::class.java, RETURNS_DEEP_STUBS))
        }
    }

    private val bot: Bot
    private val npc = mock(Npc::class.java)
    private val actions = mock(BotActionHandler::class.java)
    private var noRoute = 0

    init {
        val shared = world
        bot = mock(Bot::class.java, RETURNS_DEEP_STUBS)
        `when`(bot.world).thenReturn(shared)
        `when`(bot.state).thenReturn(EntityState.ACTIVE)
        `when`(bot.isAlive).thenReturn(true)
        `when`(bot.position).thenReturn(Position(3200, 3200))
        `when`(bot.walking.isEmpty).thenReturn(true)
        `when`(bot.navigator.currentPending).thenReturn(null)
        `when`(npc.state).thenReturn(EntityState.ACTIVE)
        `when`(npc.isAlive).thenReturn(true)
        `when`(npc.isViewableFrom(bot)).thenReturn(true)
        `when`(npc.combatDef()).thenReturn(mock(NpcCombatDefinition::class.java))
        `when`(world.collisionManager.reached(any(Locatable::class.java), eq(npc),
            eq(InteractionPolicy.STANDARD_SIZE))).thenAnswer { it.arguments[0] != bot }
    }

    /** Every walk ends with the NPC one tile further on. */
    private fun approach(result: WebWalkResult): Boolean = runBlocking {
        var at = Position(3202, 3200)
        `when`(npc.position).thenAnswer { at }
        doAnswer {
            at = at.translate(1, 0)
            result
        }.`when`(actions).webWalkToAnyResult(anyCollection())
        BotInteractionActionHandler(bot, actions).approachReportingRoute(npc, 60.seconds, { noRoute++ }, { true })
    }

    @Test
    fun aShopkeeperWhoKeepsStrollingIsApproached() {
        assertTrue(approach(WebWalkResult(true, "walked")))
    }

    @Test
    fun aShopkeeperBehindAWallIsNot() {
        val walls = mock(CollisionView::class.java)
        `when`(walls.get(org.mockito.Mockito.anyInt(), org.mockito.Mockito.anyInt(), org.mockito.Mockito.anyInt()))
            .thenReturn(CollisionFlag.LOC)
        `when`(world.collisionManager.view(true)).thenReturn(walls)
        try {
            assertFalse(approach(WebWalkResult(true, "walked")))
        } finally {
            // The collision map is shared with the other tests.
            `when`(walls.get(org.mockito.Mockito.anyInt(), org.mockito.Mockito.anyInt(), org.mockito.Mockito.anyInt()))
                .thenReturn(0)
        }
    }

    @Test
    fun aShopkeeperWithoutARouteIsNot() {
        assertFalse(approach(WebWalkResult(false, "no route", failure = WebWalkFailure.NO_ROUTE)))
        assertEquals(1, noRoute)
    }
}
