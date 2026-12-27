package game.obj.crossings

import api.bot.script.InventoryProductionFixtures
import api.bot.webwalk.TestCache
import api.bot.webwalk.generate.AreaPassageSpec
import engine.controllers.WildernessDitch
import engine.controllers.WildernessLocatableController
import engine.spawn.NewerMap
import io.luna.game.model.Direction
import io.luna.game.model.Position
import io.luna.game.model.collision.CollisionFlag
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

/**
 * Checks that the Wilderness Ditch closes the whole south of the Wilderness, and where the Wilderness begins behind it.
 *
 * @author cbartram
 */
class WildernessDitchTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun load() = InventoryProductionFixtures.initialize()
    }

    private val map by lazy {
        TestCache.require377()
        NewerMap((45..53).flatMap { x -> (54..56).map { x to it } }.toSet())
    }

    private val jumps by lazy { AreaPassageSpec.ALL.filter { WildernessDitch.separates(it.from, it.to) } }

    private fun free(tile: Position): Boolean {
        val solid = CollisionFlag.LOC or CollisionFlag.GROUND_DECOR or CollisionFlag.BLOCK_WALK
        return map.flags(tile.x, tile.y, tile.z) and solid == 0
    }

    @Test
    fun nothingLeadsIntoTheWildernessWithoutAJump() {
        val bounds = 2880..3455
        val open = ArrayDeque(bounds.flatMap { x -> listOf(3512, 3516, 3518).map { Position(x, it) } }.filter(::free))
        val seen = open.toHashSet()
        while (open.isNotEmpty()) {
            val from = open.removeFirst()
            for (direction in listOf(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST)) {
                val to = from.translate(1, direction)
                if (to.x in bounds && to.y in 3456..3647 && to !in seen && map.canStep(from, direction)) {
                    seen += to
                    open += to
                }
            }
        }
        assertEquals(emptyList<Position>(), seen.filter { WildernessLocatableController.levelAt(it) > 0 }.take(20))
    }

    @Test
    fun theWildernessBeginsBehindTheDitch() {
        for (tile in listOf(Position(3087, 3520), Position(3087, 3523), Position(3087, 3524), Position(3010, 3530),
                            Position(3015, 3540))) {
            assertEquals(0, WildernessLocatableController.levelAt(tile), "$tile")
        }
        assertEquals(1, WildernessLocatableController.levelAt(Position(3087, 3525)))
        assertEquals(2, WildernessLocatableController.levelAt(Position(3087, 3528)))
        assertTrue(WildernessLocatableController.levelAt(Position(2995, 3531)) > 0)
        assertTrue(WildernessLocatableController.levelAt(Position(3015, 3550)) > 0)
    }

    @Test
    fun botsJumpInManyPlacesBothWays() {
        assertEquals(jumps.map { it.from to it.to }.toSet(), jumps.map { it.to to it.from }.toSet())
        for (run in WildernessDitch.RUNS) {
            val columns = jumps.map { it.from.x }.filter { it in run }.distinct().sorted()
            assertTrue(columns.first() - run.first <= 8 && run.last - columns.last() <= 8, "$run $columns")
            assertTrue(columns.zipWithNext().all { (a, b) -> b - a <= 9 }, "$columns")
        }
    }

    @Test
    fun bothEndsOfEveryJumpCanBeStoodOn() {
        val ditch = AreaPassageSpec.ALL.filter { it.objectIds == DitchJump.ids }
        assertEquals(emptyList<Position>(), ditch.map { it.from }.filterNot(::free))
        for (run in WildernessDitch.RUNS) {
            for (x in run) {
                for (y in WildernessDitch.SOUTH + 1 until WildernessDitch.NORTH) {
                    assertFalse(free(Position(x, y)), "$x, $y")
                }
            }
        }
    }

    @Test
    fun whoeverStandsInTheDitchIsMovedBesideIt() {
        assertEquals(Position(3087, 3520), WildernessDitch.clear(Position(3087, 3521)))
        assertEquals(Position(3087, 3523), WildernessDitch.clear(Position(3087, 3522)))
        assertEquals(Position(2995, 3531), WildernessDitch.clear(Position(2996, 3531)))
        assertEquals(Position(2998, 3531), WildernessDitch.clear(Position(2997, 3531)))
        for (tile in listOf(Position(3087, 3520), Position(3087, 3523), Position(3130, 3521),
                            Position(3087, 3521, 1))) {
            assertEquals(tile, WildernessDitch.clear(tile))
        }
    }

    @Test
    fun onlyTheWayNorthAndWestLeadsIn() {
        assertTrue(DitchJump.entering(Position(3087, 3520), Position(3087, 3523)))
        assertFalse(DitchJump.entering(Position(3087, 3523), Position(3087, 3520)))
        assertTrue(DitchJump.entering(Position(2998, 3531), Position(2995, 3531)))
        assertFalse(DitchJump.entering(Position(2995, 3531), Position(2998, 3531)))
    }
}
