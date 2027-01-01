package api.bot.action

import api.bot.script.BotScript
import io.luna.game.action.ActionType
import io.luna.game.model.mob.bot.Bot
import kotlin.time.Duration.Companion.minutes
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

/**
 * How long a bot believes the route planner about a shop.
 *
 * @author cbartram
 */
internal class BotShopVisitsTest {

    private fun holds(found: Boolean?, minutes: Int) = BotShopVisits.holds(found, minutes.minutes.inWholeNanoseconds)

    @Test
    fun theClickThatIsStillPendingDoesNotEndTheWaitForTheWindow() {
        val bot = mock(Bot::class.java, RETURNS_DEEP_STUBS)
        `when`(bot.health).thenReturn(10)
        `when`(bot.actions.size(ActionType.STRONG)).thenReturn(1)
        assertFalse(BotScript.ActionSafety.NON_COMBAT.allows(bot))
        assertTrue(BotShopVisits.awaitsWindow(bot))
        `when`(bot.combat.inCombat()).thenReturn(true)
        assertFalse(BotShopVisits.awaitsWindow(bot))
    }

    @Test
    fun aWayThatWasNotFoundIsSoonAskedForAgain() {
        assertTrue(holds(false, 9))
        assertFalse(holds(false, 11))
    }

    @Test
    fun aWayThatWasFoundAndAQuestionThatIsStillOpenHoldLonger() {
        assertTrue(holds(true, 59))
        assertTrue(holds(null, 59))
        assertFalse(holds(true, 61))
    }
}
