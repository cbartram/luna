package game.content.poisonWaste

import api.bot.webwalk.TestCache
import engine.spawn.NewerMap
import game.content.fairyRings.FairyRingSite
import io.luna.game.model.Direction
import io.luna.game.model.Position
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The island of fairy ring DLR in the Poison Waste, as built into the installed cache.
 *
 * @author cbartram
 */
class PoisonWasteTest {

    @Test
    fun theIslandOfTheRingLeadsNowhereOnFoot() {
        TestCache.require377()
        val map = NewerMap(setOf(34 to 47, 34 to 48, 34 to 49))
        val ring = FairyRingSite.DLR.ring
        val arrival = Direction.WNES.map { ring.translate(1, it) }.filter { map.flags(it.x, it.y, it.z) == 0 }
        val seen = HashSet<Position>(arrival)
        val queue = ArrayDeque(arrival)
        while (queue.isNotEmpty() && seen.size < 200) {
            val from = queue.removeFirst()
            for (direction in Direction.WNES) {
                val next = from.translate(1, direction)
                if (map.canStep(from, direction) && seen.add(next)) queue.add(next)
            }
        }
        assertTrue(queue.isEmpty(), "the island is open to the rest of the map")
        // Broken Handz stands by his telescope.
        assertTrue(Position(2221, 3092) in seen)
    }
}
