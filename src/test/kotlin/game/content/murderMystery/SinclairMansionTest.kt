package game.content.murderMystery

import api.bot.webwalk.TestCache
import engine.spawn.NewerMap
import game.content.fairyRings.FairyRingSite
import io.luna.game.model.Direction
import io.luna.game.model.Position
import io.luna.game.model.collision.CollisionFlag
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path

/**
 * Checks that the objects of Murder Mystery stand on the tiles that the quest and its bot name, and that each can be
 * walked to inside the Sinclair Mansion.
 *
 * @author cbartram
 */
class SinclairMansionTest {

    private val walls = mapOf(Direction.NORTH to CollisionFlag.WALL_NORTH,
                              Direction.EAST to CollisionFlag.WALL_EAST,
                              Direction.SOUTH to CollisionFlag.WALL_SOUTH,
                              Direction.WEST to CollisionFlag.WALL_WEST)

    private val doors: Set<Int> by lazy {
        listOf("doors", "double_doors", "gates", "imported_doors", "imported_double_doors", "imported_gates")
            .map { Files.readString(Path.of("data", "game", "world", "doors", "$it.json")) }
            .flatMap { file -> Regex("\"closed\"\\s*:\\s*(\\d+)").findAll(file).map { it.groupValues[1].toInt() } }
            .toSet()
    }

    private val map by lazy {
        TestCache.require377()
        NewerMap(setOf(42 to 55), doors)
    }

    private fun reachable(start: Position): Set<Position> {
        val seen = hashSetOf(start)
        val queue = ArrayDeque(listOf(start))
        while (queue.isNotEmpty()) {
            val at = queue.removeFirst()
            for (direction in Direction.NESW) {
                val next = at.translate(1, direction)
                if (next.x in 2688..2751 && next.y in 3520..3583 && map.canStep(at, direction) && seen.add(next)) {
                    queue.add(next)
                }
            }
        }
        return seen
    }

    /** If someone can stand on [tile], or beside it with no wall in between. */
    private fun Set<Position>.reaches(tile: Position) = tile in this || walls.any { (side, wall) ->
        val beside = tile.translate(1, side)
        beside in this &&
            map.flags(beside.x, beside.y, beside.z) and walls.getValue(side.opposite()) == 0 &&
            map.flags(tile.x, tile.y, tile.z) and wall == 0
    }

    private fun missing(objects: Map<Int, Position>) =
        objects.filterNot { (id, tile) -> map.isPlaced(id, tile) }.keys.toList()

    @Test
    fun theQuestObjectsStandWhereTheyAreNamed() {
        val objects = mutableMapOf(MurderEvidence.FLOUR_BARREL to MurderEvidence.flourBarrelTile,
                                   MurderEvidence.SACKS to MurderEvidence.sacksTile,
                                   MurderEvidence.WINDOW to MurderEvidence.windowTile)
        for (suspect in Sinclair.entries) {
            objects[suspect.barrel] = suspect.barrelTile
            objects[suspect.clue] = suspect.clueTile
        }
        assertEquals(emptyList<Int>(), missing(objects))
    }

    @Test
    fun theGroundFloorIsReachedFromTheRoad() {
        val walkable = reachable(Position(2741, 3550))
        val ground = Sinclair.entries.flatMap { listOf(it.barrelTile, it.clueTile, it.contact) }.filter { it.z == 0 } +
            listOf(MurderEvidence.flourBarrelTile, MurderEvidence.sacksTile, MurderEvidence.windowTile,
                   MurderEvidence.daggerTile, MurderEvidence.poisonPotTile, Position(2736, 3581), Position(2741, 3562))
        assertEquals(emptyList<Position>(), ground.filterNot { walkable.reaches(it) })
    }

    @Test
    fun theFairyRingIsReachedFromTheRoad() {
        val walkable = reachable(Position(2741, 3550))
        val ring = FairyRingSite.CJR.ring
        assertTrue(Direction.NESW.any { ring.translate(1, it) in walkable }, "The fairy ring cannot be walked to.")
    }

    @Test
    fun theUpperFloorIsReachedFromTheStaircase() {
        val walkable = reachable(Position(2736, 3580, 1))
        val upstairs = Sinclair.entries.flatMap { listOf(it.barrelTile, it.clueTile, it.contact) }.filter { it.z == 1 }
        assertEquals(emptyList<Position>(), upstairs.filterNot { walkable.reaches(it) })
    }
}
