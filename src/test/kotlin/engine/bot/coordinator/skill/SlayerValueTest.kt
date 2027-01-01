package engine.bot.coordinator.skill

import api.bot.combat.CampValue
import engine.bot.coordinator.skill.SlayerValue.Value
import game.skill.slayer.SlayerMaster
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * How the worth of places turns into the worth of Slayer tasks and masters, and into what a bot does about them.
 *
 * @author cbartram
 */
internal class SlayerValueTest {

    private fun place(coins: Double, deaths: Double = 0.0, hitpoints: Double = 0.0) =
        CampValue.Worth(coins, 100.0, deaths, hitpoints)

    @Test
    fun aTaskIsWorthItsBestPlaceThatTheBotSurvives() {
        val value = SlayerValue.value(listOf(place(10_000.0, hitpoints = 10_000.0), place(30_000.0),
            place(900_000.0, deaths = 2.0)))!!

        assertTrue(value.safe)
        assertEquals(10_000.0, value.coins)
        assertEquals(60_000.0, value.score)
    }

    @Test
    fun aTaskWithOnlyDeadlyPlacesIsNotSafeAndOneWithoutPlacesIsUnknown() {
        assertFalse(SlayerValue.value(listOf(place(900_000.0, deaths = 2.0)))!!.safe)
        assertNull(SlayerValue.value(emptyList()))
    }

    @Test
    fun aTaskGoesFirstAsFarAsItPaysAsWellAsTheBestOtherPlace() {
        assertEquals(1.0, SlayerValue.firstChance(Value(100_000.0, 0.0, true), 100_000.0))
        assertEquals(0.125, SlayerValue.firstChance(Value(50_000.0, 0.0, true), 100_000.0), 1e-9)
        assertEquals(0.0, SlayerValue.firstChance(Value(-500.0, 0.0, true), 100_000.0))
        // With no place that pays, a task that loses no more than the best of them is as good.
        assertEquals(1.0, SlayerValue.firstChance(Value(0.0, 0.0, true), -5.0))
        assertEquals(0.0, SlayerValue.firstChance(Value(-10.0, 0.0, true), -5.0))
    }

    @Test
    fun aTaskThatCannotBeJudgedOrHasToBeReplacedGoesFirst() {
        assertEquals(1.0, SlayerValue.firstChance(null, 100_000.0))
        assertEquals(1.0, SlayerValue.firstChance(Value(0.0, 0.0, false), 100_000.0))
        assertEquals(1.0, SlayerValue.firstChance(Value(0.0, 0.0, true), null))
    }

    @Test
    fun theMasterWithTheRichestTasksIsAskedMostAndTheOthersStillNowAndThen() {
        val weights = SlayerValue.masterWeights(mapOf(SlayerMaster.TURAEL to 10_000.0,
            SlayerMaster.VANNAKA to 50_000.0, SlayerMaster.CHAELDAR to 100_000.0))!!

        assertEquals(1.01, weights.getValue(SlayerMaster.CHAELDAR), 1e-9)
        assertEquals(0.135, weights.getValue(SlayerMaster.VANNAKA), 1e-9)
        assertTrue(weights.getValue(SlayerMaster.TURAEL) > 0.0)
        assertNull(SlayerValue.masterWeights(mapOf(SlayerMaster.TURAEL to 0.0)))
    }

    @Test
    fun aMasterIsWorthTheAverageOfHisTasksByTheirWeights() {
        val average = SlayerValue.average(listOf(3 to Value(10_000.0, 0.0, true), 1 to Value(50_000.0, 0.0, true)))

        assertEquals(20_000.0, average)
        assertEquals(0.0, SlayerValue.average(emptyList()))
    }

    @Test
    fun aLongTaskWorthUnderHalfOfWhatAMasterGivesIsPoor() {
        assertTrue(SlayerValue.poor(Value(10_000.0, 0.0, true), 40, 100_000.0))
        assertFalse(SlayerValue.poor(Value(60_000.0, 0.0, true), 40, 100_000.0))
        assertFalse(SlayerValue.poor(Value(10_000.0, 0.0, true), 14, 100_000.0))
    }
}
