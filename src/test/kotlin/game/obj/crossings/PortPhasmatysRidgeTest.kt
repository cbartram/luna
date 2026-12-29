package game.obj.crossings

import api.bot.webwalk.TestCache
import engine.spawn.NewerMap
import game.obj.entrances.PortPhasmatysBarrier
import io.luna.game.model.Direction
import io.luna.game.model.Position
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Checks the ground between the southern energy barrier of Port Phasmatys and the town.
 *
 * @author cbartram
 */
class PortPhasmatysRidgeTest {

    private val map by lazy {
        TestCache.require377()
        NewerMap(setOf(56 to 53, 57 to 53, 56 to 54, 57 to 54))
    }

    private val barrier by lazy { AreaCrossing.PORT_PHASMATYS_SOUTH_BARRIER.lanes }

    /** The tiles that a walk from [start] reaches, between the woods south of the town and its north end. */
    private fun reached(start: Position): Set<Position> {
        val seen = hashSetOf(start)
        val open = ArrayDeque(listOf(start))
        while (open.isNotEmpty()) {
            val at = open.removeFirst()
            for (direction in Direction.NESW) {
                val next = at.translate(1, direction)
                if (next.x in 3630..3720 && next.y in 3430..3515 && next !in seen && map.canStep(at, direction)) {
                    seen += next
                    open += next
                }
            }
        }
        return seen
    }

    /** The town side of the barriers in the west and in the north. */
    private val town = PortPhasmatysBarrier.PASSAGES.map { it.inside }

    @Test
    fun aWalkLeadsFromTheBarrierIntoTheTownAndBack() {
        for (lane in barrier) {
            val inside = reached(lane.inside)
            for (tile in town) {
                assertTrue(tile in inside, "from $lane to $tile")
                assertTrue(lane.inside in reached(tile), "from $tile to $lane")
            }
        }
    }

    @Test
    fun onlyTheBarriersLeadIn() {
        for (lane in barrier) {
            val outside = reached(lane.outside)
            assertFalse(lane.inside in outside, "past $lane")
            for (tile in town) {
                assertFalse(tile in outside, "to $tile past $lane")
            }
        }
    }
}
