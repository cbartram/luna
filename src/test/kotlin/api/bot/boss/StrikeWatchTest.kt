package api.bot.boss

import io.luna.game.model.Position
import io.luna.game.model.World
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.combat.state.PlayerCombatContext
import io.luna.game.model.mob.bot.brain.BotPersonality
import io.luna.game.model.mob.movement.WalkingNavigator
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyBoolean
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`

/**
 * Tests when a bot steps off the tiles that are about to be hit.
 *
 * @author cbartram
 */
class StrikeWatchTest {

    private val here = Position(3294, 10204, 1)
    private val safe = Position(3296, 10204, 1)
    private var place = here
    private var warned = setOf<Position>()
    private var overlooks = false
    private val navigator = mock(WalkingNavigator::class.java)
    private val combat = mock(PlayerCombatContext::class.java)

    private val bot = mock(Bot::class.java).also {
        `when`(it.position).thenAnswer { place }
        `when`(it.navigator).thenReturn(navigator)
        `when`(it.combat).thenReturn(combat)
        `when`(it.personality).thenReturn(mock(BotPersonality::class.java))
    }

    private val watch = StrikeWatch(bot, { warned }, { true }, { overlooks }) { safe }

    @Test
    fun `a bot that looks twice sees an overlooked tile after a while`() {
        var tick = 100L
        val world = mock(World::class.java)
        `when`(world.currentTick).thenAnswer { tick }
        `when`(bot.world).thenReturn(world)
        val twice = StrikeWatch(bot, { warned }, { true }, { true }, noticesAfter = 2) { safe }
        warned = setOf(here)
        twice.look()
        assertFalse(twice.isInDanger())
        tick = 102L
        assertTrue(twice.isInDanger())
        twice.look()
        verify(navigator).navigate(safe, false)
    }

    @Test
    fun `a bot stays where nothing is about to hit it`() {
        warned = setOf(safe)
        watch.look()
        assertFalse(watch.isInDanger())
        verify(navigator, never()).navigate(any(Position::class.java), anyBoolean())
    }

    @Test
    fun `a bot goes on stepping aside until it is off the tile`() {
        warned = setOf(here)
        assertTrue(watch.isInDanger())
        watch.look()
        // A bite stopped it, or its script sent it somewhere else.
        watch.look()
        verify(navigator, times(2)).navigate(safe, false)
        place = safe
        watch.look()
        verify(navigator, times(2)).navigate(safe, false)
        assertFalse(watch.isInDanger())
    }

    @Test
    fun `a bot that overlooks a warning stays, and looks again at the next one`() {
        warned = setOf(here)
        overlooks = true
        watch.look()
        overlooks = false
        watch.look()
        assertFalse(watch.isInDanger())
        verify(navigator, never()).navigate(any(Position::class.java), anyBoolean())
        warned = emptySet()
        watch.look()
        warned = setOf(here)
        watch.look()
        verify(navigator).navigate(safe, false)
    }
}
