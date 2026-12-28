package game.content.ardougne

import api.bot.webwalk.TestCache
import engine.spawn.NewerMap
import game.content.fairyRings.FairyRingSite
import game.content.sailing.ShipRoute
import io.luna.game.model.Direction
import io.luna.game.model.Position
import io.luna.util.parser.AreaFiles
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.nio.file.Path

/**
 * Checks the places of East Ardougne and the Tower of Life that come from the newer map: the spawns that stand on new
 * ground, the ways from the market to what scripts name there, and the floors of the tower.
 *
 * @author cbartram
 */
class ArdougneTest {

    private val map by lazy {
        TestCache.require377()
        NewerMap(setOf(40 to 50, 40 to 51, 41 to 50, 41 to 51, 41 to 52))
    }

    /**
     * The places that are new on these squares, as west, south, east and north.
     */
    private val replaced = listOf(intArrayOf(2591, 3262, 2639, 3297), intArrayOf(2630, 3294, 2646, 3299),
                                  intArrayOf(2643, 3296, 2655, 3307), intArrayOf(2647, 3325, 2677, 3340),
                                  intArrayOf(2664, 3252, 2687, 3276), intArrayOf(2624, 3208, 2660, 3248),
                                  intArrayOf(2603, 3239, 2623, 3248))

    private fun isNew(x: Int, y: Int) = replaced.any { (west, south, east, north) -> x in west..east && y in south..north }

    private fun reachable(start: Position): Set<Position> {
        val seen = hashSetOf(start)
        val queue = ArrayDeque(listOf(start))
        while (queue.isNotEmpty()) {
            val at = queue.removeFirst()
            for (direction in Direction.NESW) {
                val next = at.translate(1, direction)
                if (next.x in 2560..2687 && next.y in 3200..3391 && map.canStep(at, direction) && seen.add(next)) {
                    queue.add(next)
                }
            }
        }
        return seen
    }

    private fun standable(tile: Position) =
        Direction.NESW.any { map.canStep(tile.translate(-1, it), it) }

    @Test
    fun nothingSpawnsOnBlockedGround() {
        val npcs = AreaFiles.read(Path.of("data/game/world/npc_spawns.jsonc")).map { it.asJsonObject }
        // The zoo animals of 1215 sit on their rocks, as they do on the 377 map.
        val blocked = npcs.filterNot { it.has("on_furniture") || it["id"]?.asInt == 1215 }.map {
            val position = it.getAsJsonObject("position")
            Position(position["x"].asInt, position["y"].asInt, position["z"].asInt) to it["id"]?.asInt
        }.filter { (at, _) -> isNew(at.x, at.y) && !standable(at) }
        assertEquals(emptyList<Any>(), blocked)
    }

    @Test
    fun theMonkeyCageCanBeStoodIn() {
        assertEquals(true, standable(Position(2604, 3281)))
    }

    @Test
    fun theMarketLeadsToTheNewPlaces() {
        val walkable = reachable(Position(2662, 3304))
        val tiles = listOf(
            // The tower's door, both fairy rings, the path to the old road and the unicorns' side of the zoo.
            Position(2649, 3226), FairyRingSite.DJP.ring.translate(-1, Direction.WEST), Position(2604, 3243),
            // The captain, the trading ship and the gangplank.
            ShipRoute.ARDOUGNE_TO_BRIMHAVEN.departure, Position(2678, 3275), Position(2683, 3266),
            // The monkey's cage, the zoo's exit, the house north of the market and the thieving places.
            Position(2602, 3274), Position(2657, 3330), Position(2629, 3295),
            Position(2661, 3306), Position(2654, 3241), Position(2598, 3229),
            // Where two treasure maps are dug up.
            Position(2650, 3231), Position(2599, 3267))
        assertEquals(emptyList<Position>(), tiles.filterNot { it in walkable })
    }

    @Test
    fun theFloorsOfTheTowerAreWalkable() {
        // The stairs of the ground floor and the floor above, and the ladder under the roof.
        assertEquals(true, Position(2645, 3218) in reachable(Position(2649, 3224)))
        assertEquals(true, Position(2651, 3219, 1) in reachable(Position(2645, 3221, 1)))
        assertEquals(true, Position(2647, 3220, 2) in reachable(Position(2652, 3218, 2)))
    }

    @Test
    fun theStairsOfTheHouseWestOfTheMarketLandOnOpenGround() {
        val landings = listOf(Position(2648, 3301, 1), Position(2645, 3302), Position(2649, 3296, 1))
        assertEquals(emptyList<Position>(), landings.filterNot(::standable))
    }

    @Test
    fun theShipFromBrimhavenLandsOnTheDeck() {
        assertEquals(true, standable(ShipRoute.BRIMHAVEN_TO_ARDOUGNE.destination))
    }
}
