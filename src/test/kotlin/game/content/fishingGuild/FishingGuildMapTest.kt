package game.content.fishingGuild

import api.bot.webwalk.TestCache
import engine.spawn.NewerMap
import game.skill.fishing.fishingSpot.FishingSpotArea
import io.luna.game.model.Direction
import io.luna.game.model.Position
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Checks on the map of the Fishing Guild that the fishing spots, the bank and the watch tower of Dwarf Cannon can be
 * reached.
 *
 * @author cbartram
 */
class FishingGuildMapTest {

    private val map by lazy {
        TestCache.require377()
        NewerMap(setOf(40 to 53))
    }

    private fun walkableFrom(start: Position, doors: List<Pair<Position, Position>> = emptyList()): Set<Position> {
        val seen = hashSetOf(start)
        val queue = ArrayDeque(listOf(start))
        while (queue.isNotEmpty()) {
            val at = queue.removeFirst()
            for (direction in Direction.NESW) {
                val next = at.translate(1, direction)
                if (next.x in 2560..2623 && next.y in 3392..3455 &&
                    (map.canStep(at, direction) || at to next in doors || next to at in doors) && seen.add(next)) {
                    queue.add(next)
                }
            }
        }
        return seen
    }

    /**
     * The tiles behind the door of the guild, past the door on the far side of the entrance hall.
     */
    private val grounds by lazy {
        walkableFrom(Position(2611, 3394), listOf(Position(2611, 3398) to Position(2611, 3399)))
    }

    @Test
    fun everyFishingSpotIsOnWaterBesideTheGuildGrounds() {
        val spots = FishingSpotArea.FISHING_GUILD.tiles
        assertEquals(23, spots.toSet().size)
        assertEquals(emptyList<Position>(), spots.filterNot { map.isWater(it.x, it.y, 0) })
        assertEquals(emptyList<Position>(), spots.filterNot { spot ->
            Direction.NESW.any { spot.translate(1, it) in grounds }
        })
    }

    @Test
    fun theDoorAndTheBankStayInsideTheGuild() {
        assertTrue(map.isPlaced(FishingGuild.DOOR, Position(2611, 3394)))
        assertTrue(Position(2586, 3418) in grounds)
        assertTrue(Position(2611, 3393) !in grounds) { "the guild can be entered past its door" }
    }

    @Test
    fun theWatchTowerOfDwarfCannonKeepsItsLadders() {
        assertTrue(map.isPlaced(1747, Position(2570, 3441)))
        assertTrue(map.isPlaced(1747, Position(2570, 3443, 1)))
        val outside = walkableFrom(Position(2590, 3440))
        assertTrue(Direction.NESW.any { Position(2570, 3441).translate(1, it) in outside })
    }
}
