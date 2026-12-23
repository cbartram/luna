package game.content.barrows

import api.bot.webwalk.TestCache
import api.bot.webwalk.generate.WebWalkDoorGenerator
import game.content.barrows.BarrowsTunnels.Place
import game.content.barrows.BarrowsTunnels.Room
import io.luna.game.model.Position
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/**
 * Checks the way through the Barrows tunnels for every maze that a run can have, and against the doors of the real map.
 *
 * @author cbartram
 */
class BarrowsTunnelsTest {

    /**
     * Follows the route from [start] to [goal], and returns the doors it opens.
     */
    private fun walk(state: Int, start: Room, goal: Room): List<BarrowsDoor> {
        val doors = ArrayList<BarrowsDoor>()
        var room = start
        while (room != goal) {
            assertTrue(doors.size < 9, "Going round in circles: $doors")
            val leave = checkNotNull(BarrowsTunnels.next(state, room.centre, goal)) { "No way on from $room" }
            assertEquals(0, leave.door.locked.read(state), "${leave.door} is locked")
            assertEquals(room, leave.room)
            // From inside the corridor the route leads out at the other end, not back.
            val enter = checkNotNull(BarrowsTunnels.next(state, corridor(leave.door), goal))
            assertEquals(leave.door, enter.door)
            assertNotEquals(room, enter.room)
            doors += leave.door
            room = enter.room
        }
        return doors
    }

    /**
     * A tile within the corridor of [door].
     */
    private fun corridor(door: BarrowsDoor): Position = when (door) {
        BarrowsDoor.A -> Position(3551, 9720)
        BarrowsDoor.B -> Position(3526, 9694)
        BarrowsDoor.C -> Position(3534, 9703)
        BarrowsDoor.D -> Position(3543, 9711)
        BarrowsDoor.E -> Position(3551, 9703)
        BarrowsDoor.F -> Position(3560, 9711)
        BarrowsDoor.G -> Position(3568, 9703)
        BarrowsDoor.H -> Position(3577, 9694)
        BarrowsDoor.I -> Position(3543, 9694)
        BarrowsDoor.J -> Position(3560, 9694)
        BarrowsDoor.K -> Position(3534, 9686)
        BarrowsDoor.L -> Position(3551, 9686)
        BarrowsDoor.M -> Position(3568, 9686)
        BarrowsDoor.N -> Position(3543, 9677)
        BarrowsDoor.O -> Position(3560, 9677)
        BarrowsDoor.P -> Position(3551, 9669)
    }

    @Test
    fun everyMazeLeadsToTheChestAndBackToItsLadder() {
        for (chamber in BarrowsChamber.entries) for (exit in chamber.doors) for (chest in BarrowsMaze.chestDoors) {
            val state = BarrowsMaze.layout(0, chamber, exit, chest)
            val ladder = BarrowsTunnels.room(chamber)
            assertEquals(Place.InRoom(ladder), BarrowsTunnels.place(chamber.arrival))

            val there = walk(state, ladder, Room.CHEST)
            assertEquals(exit, there.first())
            assertEquals(chest, there.last())
            val back = walk(state, Room.CHEST, ladder)
            assertEquals(chest, back.first())
            assertEquals(exit, back.last())
            assertEquals(there.size, back.size)
        }
    }

    @Test
    fun corridorsAndRoomsAreToldApart() {
        for (door in BarrowsDoor.entries) assertEquals(Place.InCorridor(door), BarrowsTunnels.place(corridor(door)))
        for (room in Room.entries) assertEquals(Place.InRoom(room), BarrowsTunnels.place(room.centre))
        assertEquals(Place.InRoom(Room.CHEST), BarrowsTunnels.place(BarrowsChest.position))
        assertNull(BarrowsTunnels.place(Position(3551, 9695, 3)))
        assertNull(BarrowsTunnels.place(Position(3551, 3295)))
    }

    @Test
    fun noRouteWithoutAnOpenDoor() {
        val state = BarrowsDoor.entries.fold(0) { value, door -> door.locked.write(value, 1) }
        assertNull(BarrowsTunnels.next(state, Room.NORTH_WEST.centre, Room.CHEST))
        assertNull(BarrowsTunnels.next(state, corridor(BarrowsDoor.D), Room.CHEST))
        assertNull(BarrowsTunnels.next(0, Room.CHEST.centre, Room.CHEST))
    }

    @Test
    fun everyDoorOfTheMapStandsAtTheEndOfItsCorridor() {
        TestCache.require377()
        val ids = BarrowsDoor.entries.flatMap { door -> listOf(door.leftId to door, door.rightId to door) }.toMap()
        val placements = WebWalkDoorGenerator.loadMap().objectSet.filter { it.objectId in ids }
        assertEquals(4 * BarrowsDoor.entries.size, placements.size)
        for ((door, leaves) in placements.groupBy { ids.getValue(it.objectId) }) {
            val ends = leaves.groupBy { leaf -> Room.entries.single { BarrowsTunnels.opensInto(leaf.position, it) } }
            assertEquals(2, ends.size, "$door")
            ends.forEach { (room, pair) ->
                assertEquals(setOf(door.leftId, door.rightId), pair.map { it.objectId }.toSet(), "$door at $room")
                pair.forEach { assertEquals(Place.InCorridor(door), BarrowsTunnels.place(it.position)) }
                // With only this corridor open, the route from one of its rooms to the other is through this door.
                val state = BarrowsDoor.entries.fold(0) { value, other -> other.locked.write(value, if (other == door) 0 else 1) }
                assertEquals(BarrowsTunnels.Step(door, room),
                             BarrowsTunnels.next(state, room.centre, ends.keys.first { it != room }))
            }
        }
    }
}
