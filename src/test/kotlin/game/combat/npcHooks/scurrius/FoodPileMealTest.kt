package game.combat.npcHooks.scurrius

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * Checks how long players wait between two meals from the food piles of Scurrius.
 *
 * @author cbartram
 */
class FoodPileMealTest {

    private val now = 1_800_000_000_000L

    @Test
    fun firstMealIsFree() = assertEquals(0, FoodPileMeal.wait(0, now))

    @Test
    fun nextMealIsFiveMinutesLater() {
        assertEquals(300_000, FoodPileMeal.wait(now, now))
        assertEquals(1, FoodPileMeal.wait(now, now + 299_999))
        assertEquals(0, FoodPileMeal.wait(now, now + 300_000))
    }

    @Test
    fun aClockThatWasSetBackDoesNotKeepPlayersHungry() = assertEquals(0, FoodPileMeal.wait(now + 60_000, now))
}
