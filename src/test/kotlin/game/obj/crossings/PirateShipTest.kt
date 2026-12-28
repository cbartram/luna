package game.obj.crossings

import api.bot.webwalk.TestCache
import engine.spawn.NewerMap
import io.luna.game.model.Direction
import io.luna.game.model.Position
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Checks that the pirate shipwreck at the east coast of the Wilderness is boarded from the shore, and that the ladder
 * between its hold and its deck has room on both floors.
 *
 * @author cbartram
 */
class PirateShipTest {

    private val map by lazy {
        TestCache.require377()
        NewerMap(setOf(51 to 56, 52 to 55, 52 to 56, 52 to 57))
    }

    private fun reachable(start: Position): Set<Position> {
        val seen = hashSetOf(start)
        val queue = ArrayDeque(listOf(start))
        while (queue.isNotEmpty()) {
            val at = queue.removeFirst()
            for (direction in Direction.NESW) {
                val next = at.translate(1, direction)
                if (next.x in 3280..3391 && next.y in 3560..3670 && map.canStep(at, direction) && seen.add(next)) {
                    queue.add(next)
                }
            }
        }
        return seen
    }

    @Test
    fun theHoldIsBoardedFromTheShore() {
        val walkable = reachable(Position(3366, 3617))
        // Beside the three lockers, west of the ladder, and the bot anchor north of the wreck.
        val tiles = listOf(Position(3371, 3624), Position(3372, 3626), Position(3373, 3625), Position(3362, 3625),
                           Position(3367, 3641))
        assertEquals(emptyList<Position>(), tiles.filterNot { it in walkable })
    }

    @Test
    fun theDeckIsWalkableFromTheLadder() {
        val deck = reachable(Position(3362, 3625, 1))
        assertTrue(Position(3358, 3625, 1) in deck && Position(3365, 3625, 1) in deck) { deck.toString() }
    }
}
