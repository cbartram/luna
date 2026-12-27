package engine.controllers

import io.luna.game.model.Position

/**
 * Where the Wilderness Ditch lies. It runs along the south of the Wilderness from west to east, two tiles wide, and a short
 * piece of it runs north to south beside the valley behind the Black Knights' Fortress. Nobody can stand in it: players
 * get across by jumping.
 *
 * @author cbartram
 */
object WildernessDitch {

    /**
     * The last row south of the long ditch.
     */
    const val SOUTH = 3520

    /**
     * The row that a jump from the south lands on.
     */
    const val NORTH = 3523

    /**
     * The columns of the long ditch. Between them, the fortress and a cliff close the way.
     */
    val RUNS = listOf(2946..2992, 3041..3123, 3135..3340)

    /**
     * The rows of the short piece, and the columns beside it.
     */
    val SIDE_ROWS = 3530..3533
    const val SIDE_WEST = 2995
    const val SIDE_EAST = 2998

    /**
     * Whether [position] is in the ditch.
     */
    fun covers(position: Position): Boolean = position.z == 0 &&
        (position.y in SOUTH + 1 until NORTH && RUNS.any { position.x in it } ||
            position.y in SIDE_ROWS && position.x in SIDE_WEST + 1 until SIDE_EAST)

    /**
     * The tile beside the ditch for someone or something at [position] in it, or [position] itself outside of it.
     */
    fun clear(position: Position): Position = when {
        !covers(position) -> position
        position.y in SIDE_ROWS ->
            Position(if (position.x == SIDE_WEST + 1) SIDE_WEST else SIDE_EAST, position.y)
        else -> Position(position.x, if (position.y == SOUTH + 1) SOUTH else NORTH)
    }

    /**
     * Whether the long ditch lies between [from] and [to].
     */
    fun separates(from: Position, to: Position): Boolean = from.z == 0 && to.z == 0 &&
        (from.y <= SOUTH && to.y >= NORTH || from.y >= NORTH && to.y <= SOUTH) &&
        RUNS.any { from.x in it && to.x in it }
}
