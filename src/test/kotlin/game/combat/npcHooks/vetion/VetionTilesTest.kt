package game.combat.npcHooks.vetion

import io.luna.game.model.Position
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.random.Random

/**
 * Tests which tiles lightning and the shield of Vet'ion hit, and where his hounds appear.
 *
 * @author cbartram
 */
class VetionTilesTest {

    private val boss = Position(3294, 10201, 1)
    private val own = square(boss, 3)
    private val floor = square(Position(3286, 10194, 1), 19)

    private fun square(corner: Position, size: Int): Set<Position> =
        (0 until size).flatMapTo(HashSet()) { x -> (0 until size).map { y -> corner.translate(x, y) } }

    /** The tiles of a shield bash besides his own, from his south western tile. */
    private fun bash(x: Int, y: Int, allRound: Boolean = false): Set<Pair<Int, Int>> =
        (VetionTiles.bash(boss, boss.translate(x, y), allRound) - own).mapTo(HashSet()) { it.x - boss.x to it.y - boss.y }

    @Test
    fun `a bash at somebody in front goes two rows deep and gets wider`() {
        assertEquals(setOf(0 to 3, 1 to 3, 2 to 3, -1 to 4, 0 to 4, 1 to 4, 2 to 4, 3 to 4), bash(1, 3))
        assertEquals(setOf(0 to -1, 1 to -1, 2 to -1, -1 to -2, 0 to -2, 1 to -2, 2 to -2, 3 to -2), bash(0, -1))
        assertEquals(bash(1, 3).mapTo(HashSet()) { (x, y) -> y to x }, bash(3, 1))
        assertEquals(bash(0, -1).mapTo(HashSet()) { (x, y) -> y to x }, bash(-1, 2))
    }

    @Test
    fun `a bash at a corner goes around it`() {
        val corner = bash(3, 3)
        assertEquals(12, corner.size)
        assertTrue(corner.containsAll(listOf(3 to 3, 4 to 4, 1 to 4, 4 to 1)))
        assertEquals(corner.mapTo(HashSet()) { (x, y) -> 2 - x to 2 - y }, bash(-1, -1))
    }

    @Test
    fun `a bash at somebody below him goes all around`() {
        assertEquals(16, bash(1, 1).size)
        assertEquals(bash(1, 1), bash(1, 3, allRound = true))
    }

    @Test
    fun `standing below him never helps against a bash`() {
        for ((x, y) in listOf(1 to 3, 3 to 3, 1 to 1, -1 to 0)) {
            assertTrue(VetionTiles.bash(boss, boss.translate(x, y), false).containsAll(own))
        }
    }

    @Test
    fun `five bolts strike for one player, and never more than seven`() {
        val middle = VetionTiles.middle(boss)
        repeat(50) { seed ->
            for ((players, bolts) in listOf(1 to 5, 2 to 6, 3 to 7, 5 to 7, 10 to 7)) {
                val places = List(players) { Position(3287 + it, 10196, 1) }
                val tiles = VetionTiles.bolts(boss, places, floor, 7, Random(seed))
                assertEquals(bolts, tiles.size)
                val aimed = tiles.take(minOf(players, 7))
                assertTrue(aimed.all { tile -> places.any { it.isWithinDistance(tile, 1) } })
                assertTrue(tiles.all { it in floor })
                assertTrue(tiles.drop(aimed.size).all { it.isWithinDistance(middle, VetionTiles.STRAY_REACH) })
            }
        }
    }

    @Test
    fun `the ring of his rebirth spares the tiles below him`() {
        val ring = VetionTiles.ring(boss)
        assertEquals(12, ring.toSet().size)
        assertTrue(ring.none { bolt -> own.any { it.isWithinDistance(bolt, 1) } })
    }

    @Test
    fun `hounds stand on the floor, beside each other and him`() {
        repeat(50) { seed ->
            val places = VetionTiles.hounds(boss, floor, 2, Random(seed))
            val taken = places.flatMap { square(it, 2) }
            assertEquals(8, taken.toSet().size)
            assertTrue(taken.all { it in floor && it !in own })
        }
        assertEquals(emptyList<Position>(), VetionTiles.hounds(boss, own, 2, Random(1)))
    }

    @Test
    fun `he only bashes at those next to him or below him`() {
        assertTrue(listOf(-1 to -1, 3 to 3, 1 to 1, 0 to 3).all { (x, y) -> VetionTiles.isNear(boss, boss.translate(x, y)) })
        assertTrue(listOf(-2 to 0, 4 to 1, 1 to 5).none { (x, y) -> VetionTiles.isNear(boss, boss.translate(x, y)) })
    }
}
