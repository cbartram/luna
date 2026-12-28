package game.obj.crossings

import api.bot.webwalk.TestCache
import engine.obj.SpecialLadder
import engine.spawn.NewerMap
import io.luna.game.model.Direction
import io.luna.game.model.Position
import io.luna.game.model.collision.CollisionFlag
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Checks the tiles that the scripts of Sophanem and the Ancient Pyramid use, and the gate on the bridge to Menaphos.
 *
 * @author cbartram
 */
class SophanemTest {

    private val map by lazy {
        TestCache.require377()
        NewerMap(setOf(51 to 43, 50 to 45))
    }

    private fun free(x: Int, y: Int, z: Int = 0): Boolean {
        val solid = CollisionFlag.LOC or CollisionFlag.GROUND_DECOR or CollisionFlag.BLOCK_WALK
        return map.flags(x, y, z) and solid == 0
    }

    @Test
    fun theScriptsFindFreeTiles() {
        val tiles = listOf(
            // The way off the carpet, the hole in the east wall and the rock that leads back.
            3286 to 2813, 3320 to 2796, 3319 to 2796,
            // The door, the ladder and the tunnel of the Ancient Pyramid.
            3233 to 2900, 3233 to 2898, 3233 to 2896, 3233 to 2887)
        assertEquals(emptyList<Pair<Int, Int>>(), tiles.filterNot { (x, y) -> free(x, y) })
    }

    @Test
    fun theLaddersOfTheTemplesHaveRoomWhereTheyLead() {
        val ladders = SpecialLadder.values().filter { it.name.startsWith("SOPHANEM_") }
        assertEquals(10, ladders.size)
        for (ladder in ladders.map { it.destination }) {
            val tiles = listOf(ladder) + Direction.NESW.map { ladder.translate(1, it) }
            assertTrue(tiles.any { free(it.x, it.y, it.z) }, "$ladder")
        }
    }

    @Test
    fun onlyTheCrossingLeadsOverTheBridge() {
        for (y in 2784..2785) {
            assertTrue(free(3264, y) && free(3266, y), "ends of the lane at $y")
            assertFalse(map.canStep(Position(3264, y), Direction.EAST), "the gate at $y")
        }
    }
}
