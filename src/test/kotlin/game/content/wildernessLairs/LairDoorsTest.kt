package game.content.wildernessLairs

import engine.spawn.NewerMap
import game.obj.crossings.ImportedObjects
import io.luna.game.model.Direction
import io.luna.game.model.Position
import io.luna.game.model.mob.interact.InteractionPolicy
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * Checks the doors of the Wilderness lairs on the installed map: each object is there and in reach of the tile that bots use
 * it from, and nobody arrives in a wall.
 *
 * @author cbartram
 */
class LairDoorsTest {

    private data class Door(val name: String, val id: Int, val obj: Position, val from: Position)

    private val ways: List<WildernessLairs.Way> = WildernessLairs.ENTRANCES + WildernessLairs.EXITS

    private val doors: List<Door> = ways.map { Door("${it.lair} ${it.id}", it.id, it.obj, it.from) } +
        WildernessLairs.DEN_EXITS.map { Door("den exit ${it.id}", it.id, it.obj, it.from) }

    private val landings: List<Position> = ways.map { it.to } + WildernessLairs.ESCAPE_POINTS + WildernessLair.entries.map { it.outside }

    private val map: NewerMap by lazy {
        NewerMap((doors.flatMap { listOf(it.obj, it.from) } + landings).map { it.x / 64 to it.y / 64 }.toSet())
    }

    private fun isOpen(tile: Position) =
        Direction.NESW.any { map.canStep(tile.translate(1, it), it.opposite()) }

    @Test
    fun everyDoorIsThereAndInReach() {
        val problems = doors.mapNotNull { door ->
            val obj = map.placedObjects.find { it.position == door.obj && it.id == ImportedObjects.number(door.id) }
            when {
                obj == null -> "${door.name}: no object at ${door.obj}"
                isOpen(door.from) && map.world.collisionManager.reached(door.from, obj, InteractionPolicy.STANDARD_SIZE) -> null
                else -> {
                    val near = (-4..6).flatMap { x -> (-4..6).map { y -> Position(door.obj.x + x, door.obj.y + y, door.obj.z) } }
                        .filter { isOpen(it) && map.world.collisionManager.reached(it, obj, InteractionPolicy.STANDARD_SIZE) }
                    "${door.name}: not used from ${door.from}, but from $near"
                }
            }
        }
        assertEquals(emptyList<String>(), problems)
    }

    @Test
    fun everyWayLeadsToAnOpenTile() {
        assertEquals(emptyList<Position>(), landings.filterNot(::isOpen))
    }
}
