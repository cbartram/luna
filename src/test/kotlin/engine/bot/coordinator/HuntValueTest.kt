package engine.bot.coordinator

import api.bot.combat.CampValue
import api.bot.script.EquipmentDropPlan
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.pow

/**
 * The worth of a trip of a drop hunt, the food that it eats, and how an outing goes on over several trips.
 *
 * @author cbartram
 */
class HuntValueTest {

    private fun foe(loot: Double, taken: Double = 0.1, spawns: Int = 10) =
        CampValue.Foe(100, 1.0, taken, 50, spawns, loot)

    @Test
    fun aTripIsWorthTheWantedItemAndEveryOtherDrop() {
        // 100 ticks a fight and 10 to the next one leave 900 / 110 kills.
        val kills = 900.0 / 110.0
        val trip = checkNotNull(HuntValue.trip(listOf(foe(500.0)), 0.01, 10_000L, 20))
        assertEquals(kills, trip.kills, 1e-9)
        // The hunt ends at the wanted drop, so the other loot counts for the kills until then.
        val found = 1.0 - 0.99.pow(kills)
        assertEquals(found / 0.01, trip.expected, 1e-9)
        assertEquals(found / 0.01 * 500.0 + found * 10_000, trip.coins, 1e-6)
    }

    @Test
    fun aTripEatsWhatTheMonstersHit() {
        // 10 damage a fight, 8.2 kills and food that heals 20.
        assertEquals(5, checkNotNull(HuntValue.trip(listOf(foe(0.0)), 0.0, 0L, 20)).bites)
        assertEquals(17, checkNotNull(HuntValue.trip(listOf(foe(0.0, taken = 0.4)), 0.0, 0L, 20)).bites)
        assertEquals(0, checkNotNull(HuntValue.trip(listOf(foe(0.0, taken = 0.0)), 0.0, 0L, 20)).bites)
    }

    @Test
    fun fewSpawnsHoldTheKillsBack() {
        // One monster is back 50 ticks after each fight of 100, which makes 6 kills.
        assertEquals(6.0, checkNotNull(HuntValue.trip(listOf(foe(0.0, spawns = 1)), 0.0, 0L, 20)).kills, 1e-9)
    }

    @Test
    fun othersAtTheCampShareWhatComesBack() {
        // Ten monsters feed 60 kills a trip, which nine others and the bot share.
        val foes = listOf(foe(0.0))
        assertEquals(900.0 / 110.0, checkNotNull(HuntValue.trip(foes, 0.0, 0L, 20, others = 3)).kills, 1e-9)
        assertEquals(6.0, checkNotNull(HuntValue.trip(foes, 0.0, 0L, 20, others = 9)).kills, 1e-9)
    }

    @Test
    fun aLikelyDropEndsTheHuntBeforeTheOtherLootIsGot() {
        val trip = checkNotNull(HuntValue.trip(listOf(foe(500.0)), 0.5, 1_000L, 20))
        assertTrue(trip.expected < 2.0, trip.toString())
        assertTrue(trip.coins < 2 * 500.0 + 1_000, trip.toString())
    }

    @Test
    fun onlyWhatFitsInTheBagCounts() {
        val drops = listOf(HuntValue.Drop(1_000, 3.0, false), HuntValue.Drop(100, 20.0, false),
            HuntValue.Drop(2, 500.0, true), HuntValue.Drop(5, 20.0, false))
        assertEquals(3 * 1_000.0 + 5 * 100 + 1_000, HuntValue.carried(drops, 8), 1e-9)
        assertEquals(1_000.0, HuntValue.carried(drops, 0), 1e-9)
    }

    @Test
    fun theTimeOfTheTripsCountsFromTheArrival() {
        val now = 1_000_000L
        val way = EquipmentDropPlan.MAX_WAY_MILLIS
        val length = EquipmentDropPlan.TRIP_MILLIS
        val plan = EquipmentDropPlan("ZONE:4121", 4121, false, 0, now + way + length, 100_000, mapOf(379 to 20),
            mapOf(379 to 10L), 0, lastOwned = mapOf(379 to 20), startedAt = now, minimumBid = 10, length = length)
        val arrival = now + 7 * 60_000
        assertTrue(plan.mayContinue(arrival))
        plan.arrive(arrival)
        assertTrue(plan.mayContinue(arrival + length - 1))
        assertFalse(plan.mayContinue(arrival + length))
        // A bot that never gets there gives up when only the time of the trips is left.
        val lost = EquipmentDropPlan.load(EquipmentDropPlan("ZONE:4121", 4121, false, 0, now + way + length,
            100_000, mapOf(379 to 20), mapOf(379 to 10L), 0, lastOwned = mapOf(379 to 20), startedAt = now,
            minimumBid = 10, length = length).save())
        assertTrue(lost.mayContinue(now + way - 1))
        assertFalse(lost.mayContinue(now + way))
    }

    @Test
    fun aHuntThatIsSavedInItsSecondTripGoesOn() {
        val now = 1_000_000L
        val saved = plan(now, EquipmentDropPlan.MAX_MILLIS, 40)
        saved.arrive(now)
        saved.engage()
        saved.creditedKill()
        saved.observe(mapOf(379 to 20), 0)
        val loaded = EquipmentDropPlan.load(saved.save())
        assertEquals(now, loaded.arrivedAt)
        assertEquals(EquipmentDropPlan.MAX_MILLIS, loaded.length)
        assertEquals(1, loaded.kills)
        assertEquals(20, loaded.remainingSupply(379))
        assertTrue(loaded.mayContinue(now + EquipmentDropPlan.TRIP_MILLIS + 60_000))
    }

    private fun plan(now: Long, length: Long, food: Int) = EquipmentDropPlan("ZONE:4121", 4121, false, 0,
        now + length, 100_000, mapOf(379 to food), mapOf(379 to 10L), 0, lastOwned = mapOf(379 to food),
        startedAt = now, minimumBid = 10)

    @Test
    fun anOutingOfSeveralTripsGoesOnWhileItKillsAndHasFood() {
        val now = 1_000_000L
        val plan = plan(now, EquipmentDropPlan.MAX_MILLIS, 40)
        val secondTrip = now + EquipmentDropPlan.TRIP_MILLIS + 60_000
        plan.arrive(now)
        assertEquals(EquipmentDropPlan.MAX_KILLS, plan.maxKills)
        assertFalse(plan.mayContinue(secondTrip), "It killed nothing on the first trip.")
        assertTrue(plan.engage())
        plan.creditedKill()
        assertTrue(plan.mayContinue(secondTrip))
        // The food of the first trip is eaten, and the second one has its own.
        plan.observe(mapOf(379 to 20), 0)
        assertTrue(plan.mayContinue(secondTrip))
        plan.observe(mapOf(379 to 0), 0)
        assertFalse(plan.mayContinue(secondTrip))
    }

    @Test
    fun anOutingOfOneTripEndsAfterItsKills() {
        val plan = plan(1_000_000L, EquipmentDropPlan.TRIP_MILLIS, 20)
        assertEquals(EquipmentDropPlan.TRIP_KILLS, plan.maxKills)
        val longer = EquipmentDropPlan.load(plan(1_000_000L, EquipmentDropPlan.MAX_MILLIS, 60).save())
        assertEquals(EquipmentDropPlan.MAX_KILLS, longer.maxKills)
    }
}
