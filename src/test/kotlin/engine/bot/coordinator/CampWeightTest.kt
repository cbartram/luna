package engine.bot.coordinator

import api.bot.combat.CampValue
import api.bot.script.InventoryProductionFixtures
import api.bot.zone.SubZone
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

/**
 * How the worth of the camps turns into how much a bot prefers them for profit.
 *
 * @author cbartram
 */
internal class CampWeightTest {

    companion object {

        @JvmStatic
        @BeforeAll
        fun setUp() = InventoryProductionFixtures.initializeCombat()
    }

    private fun worth(coins: Double, deaths: Double = 0.0) = CampValue.Worth(coins, 100.0, deaths)

    @Test
    fun theBestPlaceTakesMostAndPlacesThatLoseCoinsOrLivesAlmostNone() {
        val weights = CombatCoordinator.weights(mapOf(SubZone.GOBLIN_VILLAGE to worth(100_000.0),
            SubZone.LUMBRIDGE_SWAMP to worth(50_000.0), SubZone.LUMBRIDGE_COW_PEN to worth(-1.0),
            SubZone.ICE_MOUNTAIN to worth(200_000.0, deaths = 3.0)))

        assertEquals(0.125 + 0.01, weights.getValue(SubZone.LUMBRIDGE_SWAMP), 1e-9)
        assertTrue(weights.getValue(SubZone.GOBLIN_VILLAGE) > weights.getValue(SubZone.LUMBRIDGE_SWAMP))
        assertTrue(weights.getValue(SubZone.LUMBRIDGE_COW_PEN) < 1e-6)
        assertTrue(weights.getValue(SubZone.ICE_MOUNTAIN) < 1e-6)
    }

    @Test
    fun withNoPlaceThatPaysEveryPlaceIsAsGood() {
        val weights = CombatCoordinator.weights(mapOf(SubZone.GOBLIN_VILLAGE to worth(-5.0),
            SubZone.LUMBRIDGE_SWAMP to worth(0.0)))

        assertEquals(1, weights.values.distinct().size)
    }

    @Test
    fun aDeadlyPlaceIsLeftOutAlsoWhenNoPlacePays() {
        val weights = CombatCoordinator.weights(mapOf(SubZone.GOBLIN_VILLAGE to worth(-5.0),
            SubZone.LUMBRIDGE_SWAMP to worth(-5.0, deaths = 3.0)))

        assertTrue(weights.getValue(SubZone.LUMBRIDGE_SWAMP) < 1e-6)
        assertTrue(weights.getValue(SubZone.GOBLIN_VILLAGE) > 0.1)
    }
}
