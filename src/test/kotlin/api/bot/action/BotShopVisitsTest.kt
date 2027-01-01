package api.bot.action

import kotlin.time.Duration.Companion.minutes
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * How long a bot believes the route planner about a shop.
 *
 * @author cbartram
 */
internal class BotShopVisitsTest {

    private fun holds(found: Boolean?, minutes: Int) = BotShopVisits.holds(found, minutes.minutes.inWholeNanoseconds)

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
