package game.content.dragonSlayer

import api.bot.webwalk.TestCache
import engine.spawn.NewerMap
import game.obj.entrances.Entrance
import game.skill.agility.shortcut.AgilityShortcut
import io.luna.game.model.Direction
import io.luna.game.model.Position
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Checks on the map of Crandor that Dragon Slayer and the rocks can be reached from where the ship lands.
 *
 * @author cbartram
 */
class CrandorTest {

    private val map by lazy {
        TestCache.require377()
        NewerMap(setOf(43 to 50, 43 to 51, 44 to 49, 44 to 50, 44 to 51, 45 to 50, 45 to 51))
    }

    private val walkable by lazy {
        val start = DragonSlayerShip.crandor
        val seen = hashSetOf(start)
        val queue = ArrayDeque(listOf(start))
        while (queue.isNotEmpty()) {
            val at = queue.removeFirst()
            for (direction in Direction.NESW) {
                val next = at.translate(1, direction)
                if (next.x in 2780..2920 && next.y in 3190..3340 && map.canStep(at, direction) && seen.add(next)) {
                    queue.add(next)
                }
            }
        }
        seen
    }

    @Test
    fun theHoleAndTheRopeLandingAreReachedFromTheShip() {
        val hole = Position(2833, 3255)
        assertTrue(map.isPlaced(Entrance.CRANDOR_DOWN.id, hole))
        val landing = Entrance.CRANDOR_UP.landing.from(hole)
        assertTrue(landing in walkable) { "$landing" }
    }

    @Test
    fun theRocksTheMonstersAndTheClueAreReached() {
        val tiles = listOf(
            // Beside the mithril, adamantite, coal and gold rocks.
            Position(2822, 3243), Position(2835, 3244), Position(2831, 3292), Position(2861, 3286),
            // The clue scroll, the captain and the plank spawns.
            Position(2848, 3296), Position(2854, 3235), Position(2844, 3235), Position(2853, 3235),
            Position(2855, 3238), Position(2847, 3238), Position(2851, 3239))
        assertEquals(emptyList<Position>(), tiles.filterNot { it in walkable })
    }

    @Test
    fun theRocksSouthOfTheHoleLieBetweenTheirEnds() {
        val rocks = AgilityShortcut.CRANDOR_ROCKS
        assertTrue(rocks.objects.all { (id, position) -> map.isPlaced(id, position) })
        assertTrue(walkable.containsAll(rocks.ends))
    }
}
