package game.obj.entrances

import io.luna.game.model.Position

/**
 * The web tunnels of the Morytania spider cave that lead nowhere yet: the way to Araxxor and the maze of the amulet of
 * rancour, which only somebody with aranea boots gets into.
 *
 * @author cbartram
 */
object SpiderCaveTunnels {

    /**
     * The south west tile of the tunnel to Araxxor.
     */
    val ARAXXOR = Position(3683, 9801)

    /**
     * What a player reads who uses the closed tunnel at [position].
     */
    fun closedMessage(position: Position) =
        if (position == ARAXXOR) "The way to Araxxor is not open yet."
        else "There are too many webs in this tunnel, only a spider could get through."
}
