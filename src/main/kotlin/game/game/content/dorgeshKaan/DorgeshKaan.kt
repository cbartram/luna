package game.content.dorgeshKaan

import io.luna.game.model.Position

/**
 * The ways into Dorgesh Kaan, the city of the cave goblins.
 *
 * @author cbartram
 */
object DorgeshKaan {

    /** Where the bone door of the city leaves a player who comes from the mine. */
    val city = Position(2747, 5374)

    /** Where the door in the mine leaves a player who comes from the city. */
    val mine = Position(3317, 9602)

    /** Where the ladder top above the caves south of the city leaves a player, on the floor of the caves. */
    val cavesBelowLadder = Position(2715, 5241)
}
