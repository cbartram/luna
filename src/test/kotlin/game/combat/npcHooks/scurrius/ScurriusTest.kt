package game.combat.npcHooks.scurrius

import engine.bot.coordinator.skill.ScriptFixtures
import game.combat.npcHooks.scurrius.Scurrius.Strength
import game.combat.npcHooks.scurrius.ScurriusAttack.Kind
import game.combat.npcHooks.scurrius.ScurriusFight.Phase
import game.obj.entrances.ScurriusLair
import io.luna.game.model.Position
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import java.util.Random
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock

/**
 * Checks what Scurrius chooses in each phase, and the places of his fight.
 *
 * @author cbartram
 */
class ScurriusTest {

    companion object {

        @JvmStatic
        @BeforeAll
        fun initialize() = ScriptFixtures.initialize()
    }

    private val random = Random(7)

    private fun kinds(phase: Phase) = (1..500).map { Kind.choose(phase, random) }.toSet()

    @Test
    fun attacksBelongToThePhase() {
        assertEquals(setOf(Kind.TAIL, Kind.STOMP), kinds(Phase.BRAWLING))
        assertEquals(setOf(Kind.FUR, Kind.BOLT, Kind.STOMP), kinds(Phase.EATING))
        assertEquals(setOf(Kind.FUR, Kind.BOLT, Kind.STOMP), kinds(Phase.RAGING))
    }

    @Test
    fun everyAttackHasAnimationsInItsPhases() {
        for (kind in Kind.values()) {
            assertTrue(kind.animation(Phase.BRAWLING) > 0, "$kind")
            if (kind != Kind.TAIL) {
                assertTrue(kind.animation(Phase.EATING) > 0, "$kind")
                assertTrue(kind.animation(Phase.RAGING) > 0, "$kind")
            }
        }
    }

    /**
     * A longer reach than the engine allows would end every fight with an exception.
     */
    @Test
    fun attacksFromAfarReachAsFarAsTheEngineAllows() {
        val fight = ScurriusFight(mock(Npc::class.java))
        for (kind in Kind.values()) {
            val reach = ScurriusAttack(fight, mock(Player::class.java), kind).interactionPolicy.distance
            assertEquals(if (kind == Kind.TAIL) 1 else Position.VIEWING_DISTANCE, reach, "$kind")
        }
    }

    @Test
    fun heGrowsWithThePlayers() {
        assertEquals(listOf(Strength.ALONE, Strength.ALONE, Strength.PAIR, Strength.GROUP, Strength.GROUP),
                     listOf(0, 1, 2, 3, 9).map { Strength.of(it) })
        assertEquals(listOf(500, 750, 1000), Strength.values().map { it.hitpoints })
    }

    @Test
    fun onlyTheAttacksThatPrayersStopHaveAStyle() {
        assertEquals(setOf(Kind.TAIL, Kind.FUR, Kind.BOLT), Kind.values().filter { it.style != null }.toSet())
    }

    @Test
    fun rageIsFaster() {
        assertEquals(4, ScurriusAttack.speed(Phase.BRAWLING))
        assertEquals(4, ScurriusAttack.speed(Phase.EATING))
        assertEquals(3, ScurriusAttack.speed(Phase.RAGING))
    }

    @Test
    fun bricksFallOnEveryPlayerAndOnTheFloor() {
        val players = listOf(Position(3291, 9860), Position(3300, 9870))
        val tiles = Scurrius.brickTiles(players, random)
        assertTrue(tiles.containsAll(players))
        assertEquals(players.size + Scurrius.RANDOM_BRICKS, tiles.size)
        assertTrue(tiles.all { it in Scurrius.FLOOR })
    }

    @Test
    fun ratsHaveTilesOfTheirOwn() {
        repeat(100) {
            val boss = Scurrius.FoodPile.values().random().place
            val living = Scurrius.ratTiles(boss, emptyList(), Scurrius.Strength.GROUP.rats, random)
            val called = Scurrius.ratTiles(boss, living, Scurrius.Strength.GROUP.rats, random)
            val tiles = living + called
            assertEquals(2 * Scurrius.Strength.GROUP.rats, tiles.size)
            val taken = tiles.flatMap { rat -> body(rat, 2) } + body(boss, 3)
            assertEquals(taken.size, taken.toSet().size, "$boss $tiles")
            assertTrue(taken.all { it in Scurrius.FLOOR }, "$boss $tiles")
        }
    }

    @Test
    fun hePlacesHimselfOnTheFloor() {
        for (place in Scurrius.FoodPile.values().map { it.place } + Scurrius.MIDDLE) {
            assertTrue(body(place, 3).all { it in Scurrius.FLOOR && ScurriusLair.AREA.contains(it) }, "$place")
        }
    }

    @Test
    fun everyPileIsVisitedAndTheNearestMostOften() {
        val visits = (1..600).map { Scurrius.nextPile(Position(3297, 9872), random) }.groupingBy { it }.eachCount()
        assertEquals(Scurrius.FoodPile.values().toSet(), visits.keys)
        assertEquals(Scurrius.FoodPile.NORTH, visits.maxByOrNull { it.value }?.key)
    }

    @Test
    fun healingCountsThePlayers() {
        assertEquals(setOf(5, 10), (1..100).map { Scurrius.heal(1, random) }.toSet())
        assertEquals(setOf(15, 30), (1..100).map { Scurrius.heal(3, random) }.toSet())
    }

    private fun body(at: Position, size: Int) =
        (0 until size).flatMap { x -> (0 until size).map { y -> at.translate(x, y) } }
}
