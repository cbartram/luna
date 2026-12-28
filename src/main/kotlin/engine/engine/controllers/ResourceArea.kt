package engine.controllers

import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The walled Resource Area in the deep Wilderness. It is Wilderness like the land around it. Its one way in is the gate
 * on its north side, which takes a fee, and nobody stays inside over a logout.
 *
 * @author cbartram
 */
object ResourceArea {

    private val AREA = Area.of(3174, 3924, 3196, 3944)

    /**
     * The tile outside the gate.
     */
    val OUTSIDE = Position(3184, 3945)

    /**
     * The tile inside the gate.
     */
    val INSIDE = Position(3184, 3944)

    /**
     * Whether [position] is inside the walls.
     */
    fun contains(position: Position): Boolean = position.z == 0 && AREA.contains(position)

    /**
     * Where a player on [position] is put by a logout.
     */
    fun exitFor(position: Position): Position = if (contains(position)) OUTSIDE else position
}
