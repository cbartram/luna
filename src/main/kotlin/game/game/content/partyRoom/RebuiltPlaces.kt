package game.content.partyRoom

import engine.obj.LadderDestination
import io.luna.game.model.Position
import io.luna.game.model.mob.Player

/**
 * The places where the Party Room stands and stood. A character saved there can be on a tile that its building blocks,
 * or upstairs where there is no floor.
 *
 * @author cbartram
 */
object RebuiltPlaces {

    /**
     * The street south of the doors of the Party Room in Falador.
     */
    val FALADOR_STREET = Position(3045, 3369)

    /**
     * The path north of the courthouse in Seers' Village.
     */
    val SEERS_PATH = Position(2736, 3478)

    /**
     * Where [position] has to move to, or `null` if a character can stay there. [canStand] says whether a tile has a
     * floor and a way off it.
     */
    fun exitFrom(position: Position, canStand: (Position) -> Boolean = LadderDestination::canLand): Position? = when {
        // The courthouse has no upper floor.
        position.x in 2727..2747 && position.y in 3459..3477 ->
            SEERS_PATH.takeIf { position.z > 0 || !canStand(position) }

        position.x in 3034..3058 && position.y in 3369..3388 ->
            FALADOR_STREET.takeIf { !canStand(position) }

        else -> null
    }

    /**
     * Moves [plr] out of a rebuilt building.
     */
    fun leave(plr: Player) {
        exitFrom(plr.position)?.let { plr.move(it) }
    }
}
