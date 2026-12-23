package game.content.barrows

import io.luna.game.model.Position

/**
 * The layout of the Barrows tunnels: nine [Room]s in a grid of three by three, joined by the corridors of
 * [BarrowsDoor]. Every corridor has a pair of doors at both ends, and both pairs share its [BarrowsDoor] and lock.
 *
 * Rooms are 12 tiles wide with 5 tiles of corridor between them. The doors [BarrowsDoor.A], [BarrowsDoor.B],
 * [BarrowsDoor.H] and [BarrowsDoor.P] belong to the long corridors that run around the outside of the grid.
 *
 * @author cbartram
 */
object BarrowsTunnels {

    /**
     * A room of the tunnels, by its place in the grid counted from the south west.
     */
    enum class Room(val column: Int, val row: Int) {
        SOUTH_WEST(0, 0), SOUTH(1, 0), SOUTH_EAST(2, 0),
        WEST(0, 1), CHEST(1, 1), EAST(2, 1),
        NORTH_WEST(0, 2), NORTH(1, 2), NORTH_EAST(2, 2);

        /**
         * The middle of the room, which is a corner of four tiles.
         */
        val centre = Position(WEST_EDGE + column * SPACING + ROOM_SIZE / 2, SOUTH_EDGE + row * SPACING + ROOM_SIZE / 2)
    }

    /**
     * Where something is in the tunnels.
     */
    sealed interface Place {
        data class InRoom(val room: Room) : Place
        data class InCorridor(val door: BarrowsDoor) : Place
    }

    /**
     * The next door to open on a route.
     *
     * @property door The corridor's door.
     * @property room The room at the end of the corridor whose doors are to be opened: the one to leave by, or from
     * within the corridor the one to enter.
     */
    data class Step(val door: BarrowsDoor, val room: Room)

    private const val WEST_EDGE = 3529
    private const val SOUTH_EDGE = 9672
    private const val ROOM_SIZE = 12
    private const val SPACING = 17
    private const val GRID_SIZE = 2 * SPACING + ROOM_SIZE

    /**
     * How far a room's doors are from its [Room.centre] at most. The doors at the other end of the corridor are further.
     */
    private const val DOOR_REACH = 7

    /**
     * The two rooms each corridor joins.
     */
    private val corridors: Map<BarrowsDoor, Pair<Room, Room>> = mapOf(
        BarrowsDoor.A to (Room.NORTH_WEST to Room.NORTH_EAST), BarrowsDoor.B to (Room.NORTH_WEST to Room.SOUTH_WEST),
        BarrowsDoor.C to (Room.NORTH_WEST to Room.WEST), BarrowsDoor.D to (Room.NORTH_WEST to Room.NORTH),
        BarrowsDoor.E to (Room.NORTH to Room.CHEST), BarrowsDoor.F to (Room.NORTH to Room.NORTH_EAST),
        BarrowsDoor.G to (Room.NORTH_EAST to Room.EAST), BarrowsDoor.H to (Room.NORTH_EAST to Room.SOUTH_EAST),
        BarrowsDoor.I to (Room.WEST to Room.CHEST), BarrowsDoor.J to (Room.CHEST to Room.EAST),
        BarrowsDoor.K to (Room.WEST to Room.SOUTH_WEST), BarrowsDoor.L to (Room.CHEST to Room.SOUTH),
        BarrowsDoor.M to (Room.EAST to Room.SOUTH_EAST), BarrowsDoor.N to (Room.SOUTH_WEST to Room.SOUTH),
        BarrowsDoor.O to (Room.SOUTH to Room.SOUTH_EAST), BarrowsDoor.P to (Room.SOUTH_WEST to Room.SOUTH_EAST))

    /**
     * @return The room the ladder of [chamber] stands in.
     */
    fun room(chamber: BarrowsChamber): Room = when (chamber) {
        BarrowsChamber.A -> Room.NORTH_WEST
        BarrowsChamber.C -> Room.NORTH_EAST
        BarrowsChamber.G -> Room.SOUTH_WEST
        BarrowsChamber.I -> Room.SOUTH_EAST
    }

    /**
     * @return The room or corridor that [position] is in, or `null` if it is outside the tunnels.
     */
    fun place(position: Position): Place? {
        if (position.z != 0 || !BarrowsAreaListener.inside(position)) return null
        val x = position.x - WEST_EDGE
        val y = position.y - SOUTH_EDGE
        // The corridors around the outside take up everything beyond the grid.
        when {
            y >= GRID_SIZE -> return Place.InCorridor(BarrowsDoor.A)
            y < 0 -> return Place.InCorridor(BarrowsDoor.P)
            x < 0 -> return Place.InCorridor(BarrowsDoor.B)
            x >= GRID_SIZE -> return Place.InCorridor(BarrowsDoor.H)
        }
        val column = x / SPACING
        val row = y / SPACING
        val betweenColumns = x % SPACING >= ROOM_SIZE
        val betweenRows = y % SPACING >= ROOM_SIZE
        val room = Room.entries.first { it.column == column && it.row == row }
        if (!betweenColumns && !betweenRows) return Place.InRoom(room)
        if (betweenColumns && betweenRows) return null
        val next = Room.entries.first {
            it.column == column + (if (betweenColumns) 1 else 0) && it.row == row + (if (betweenRows) 1 else 0)
        }
        return Place.InCorridor(corridors.entries.first { (door, ends) ->
            !isOuter(door) && (ends == (room to next) || ends == (next to room))
        }.key)
    }

    /**
     * @return Whether the door at [position] is one of those between its corridor and [room].
     */
    fun opensInto(position: Position, room: Room): Boolean {
        // A door stands on the corridor's outermost tile. The centre is the north eastern one of four middle tiles.
        val x = position.x - room.centre.x
        val y = position.y - room.centre.y
        return x in -DOOR_REACH..DOOR_REACH - 1 && y in -DOOR_REACH..DOOR_REACH - 1
    }

    /**
     * Finds the next door on the shortest way through unlocked doors.
     *
     * @param state The run, as in [BarrowsRun.state].
     * @param from Where the walk starts.
     * @param goal The room to get to.
     * @return The door to open next, or `null` if [from] is in [goal] already or no way leads there.
     */
    fun next(state: Int, from: Position, goal: Room): Step? {
        val distances = distances(state, goal)
        return when (val place = place(from)) {
            null -> null
            is Place.InCorridor -> {
                if (place.door.locked.read(state) != 0) return null
                val ends = corridors.getValue(place.door)
                listOf(ends.first, ends.second).filter { it in distances }.minByOrNull { distances.getValue(it) }
                    ?.let { Step(place.door, it) }
            }
            is Place.InRoom -> {
                if (place.room == goal) return null
                open(state, place.room).filter { (_, room) -> room in distances }
                    .minByOrNull { (_, room) -> distances.getValue(room) }?.let { (door, _) -> Step(door, place.room) }
            }
        }
    }

    /**
     * @return How many corridors away from [goal] each room is that can be reached from it.
     */
    private fun distances(state: Int, goal: Room): Map<Room, Int> {
        val distances = linkedMapOf(goal to 0)
        val queue = ArrayDeque(listOf(goal))
        while (queue.isNotEmpty()) {
            val room = queue.removeFirst()
            for ((_, next) in open(state, room)) {
                if (next in distances) continue
                distances[next] = distances.getValue(room) + 1
                queue += next
            }
        }
        return distances
    }

    /**
     * @return The unlocked doors of [room], each with the room at the other end of its corridor.
     */
    private fun open(state: Int, room: Room): List<Pair<BarrowsDoor, Room>> = corridors.mapNotNull { (door, ends) ->
        when {
            door.locked.read(state) != 0 -> null
            ends.first == room -> door to ends.second
            ends.second == room -> door to ends.first
            else -> null
        }
    }

    private fun isOuter(door: BarrowsDoor): Boolean =
        door == BarrowsDoor.A || door == BarrowsDoor.B || door == BarrowsDoor.H || door == BarrowsDoor.P
}
