package engine.controllers

import engine.controllers.WildernessLocatableController.levelAt
import io.luna.game.model.Position
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The Wilderness below ground, dungeon by dungeon.
 *
 * @author cbartram
 */
class WildernessDungeonsTest {

    /** The map squares of the 377 map from x 2944 to 3391 and from y 9920 to 12799. */
    private val oldSquares = setOf(46 to 161, 47 to 155, 47 to 160, 47 to 161, 48 to 155, 48 to 156, 49 to 155, 49 to 156)

    private fun check(x: Int, y: Int, level: Int) {
        assertEquals(level, levelAt(Position(x, y)), "level at $x, $y")
        assertEquals(level > 0, WildernessLocatableController.inside(Position(x, y)), "Wilderness at $x, $y")
    }

    @Test
    fun `the dungeons of the 377 map`() {
        // Edgeville Dungeon, north and south of the ditch's line.
        check(3090, 9920, 1)
        check(3090, 9919, 0)
        check(3137, 10000, 11)
        check(3200, 9970, 0)
        // Wilderness Agility Course dungeon.
        check(3004, 10355, 55)
        check(2943, 10355, 0)
        // Lava Maze Dungeon.
        check(3017, 10250, 42)
        check(3072, 10250, 0)
        // Deep Wilderness Dungeon.
        check(3045, 10325, 51)
        check(3045, 10368, 0)
    }

    @Test
    fun `the newer dungeons`() {
        // Revenant Caves.
        check(3136, 10048, 17)
        check(3263, 10239, 40)
        check(3135, 10100, 0)
        check(3264, 10100, 0)
        // Wilderness Slayer Cave.
        check(3328, 10048, 17)
        check(3455, 10175, 32)
        check(3456, 10100, 0)
        check(3400, 10047, 0)
        // Wilderness God Wars Dungeon.
        check(3016, 10115, 28)
        check(3016, 10170, 28)
        check(3007, 10115, 0)
        // Vet'ion's Rest.
        check(3295, 10204, 35)
        check(3295, 10175, 0)
        // Silk Chasm.
        check(3423, 10204, 35)
        check(3456, 10204, 0)
        // Callisto's Den.
        check(3358, 10325, 40)
        check(3358, 10368, 0)
        // The Escape Caves.
        check(3360, 10240, 30)
        check(3360, 10303, 42)
        check(3327, 10270, 0)
        // Scorpia's cave.
        check(3232, 10340, 53)
        check(3264, 10340, 0)
        // The Web Chasm, Hunter's End and the Skeletal Tomb.
        check(1631, 11540, 29)
        check(1759, 11544, 21)
        check(1887, 11544, 21)
    }

    @Test
    fun `the caves and lairs which are not Wilderness`() {
        // The lair of Bryophyta, below Varrock.
        check(3214, 9940, 0)
        // The lair of the Corporeal Beast and the lair of the King Black Dragon.
        check(2974, 4384, 0)
        check(2271, 4695, 0)
    }

    @Test
    fun `the dungeon under the Ferox Enclave is not Wilderness`() {
        check(3175, 10040, 0)
        check(3160, 9990, 0)
        check(3150, 9990, 9)
    }

    @Test
    fun `every tile of the 377 map keeps its level`() {
        for ((squareX, squareY) in oldSquares) {
            for (x in squareX * 64 until squareX * 64 + 64) {
                for (y in squareY * 64 until squareY * 64 + 64) {
                    // The dungeon under the Ferox Enclave lies on tiles that nobody could reach on the 377 map.
                    if (FeroxEnclave.inDungeon(Position(x, y))) continue
                    assertEquals((y - 6400 - 3520) / 8 + 1, levelAt(Position(x, y)), "level at $x, $y")
                }
            }
        }
    }

    @Test
    fun `the rest of the earlier rectangle is Wilderness only in a newer dungeon`() {
        val added = (49..50).flatMap { x -> (157..159).map { x to it } } +
                (52..52).flatMap { x -> (157..158).map { x to it } } +
                listOf(47 to 158, 51 to 159, 52 to 160, 52 to 161, 50 to 161)
        for (squareX in 46..52) {
            for (squareY in 155..199) {
                val square = squareX to squareY
                if (square in oldSquares) continue
                for (x in squareX * 64 until squareX * 64 + 64) {
                    for (y in squareY * 64 until squareY * 64 + 64) {
                        assertEquals(square in added, levelAt(Position(x, y)) > 0, "Wilderness at $x, $y")
                    }
                }
            }
        }
    }

    @Test
    fun `the level stays across the middle of the Slayer Cave`() {
        for (y in 10048..10175) {
            assertTrue(levelAt(Position(3391, y)) > 0)
            assertEquals(levelAt(Position(3391, y)), levelAt(Position(3392, y)), "level at y $y")
        }
    }

    @Test
    fun `instances north of the dungeons are not Wilderness`() {
        assertFalse(WildernessLocatableController.inside(Position(6500, 10100)))
        assertFalse(WildernessLocatableController.inside(Position(3090, 16383)))
    }
}
