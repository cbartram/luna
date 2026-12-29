package game.content.observatory

import api.attr.Attr
import api.attr.getValue
import api.attr.setValue
import api.combat.death.PlayerGraves.graveData
import com.google.gson.JsonObject
import game.content.randomEvents.CandlelightRandomEvent
import io.luna.game.model.Position
import io.luna.game.model.mob.Player

/**
 * The goblin maze below the Observatory, which stands one map square south and west of the Smoke Devil Dungeon.
 *
 * A character whose save holds a tile of the maze where the smoke devils are now is moved into the maze at their first
 * login, together with their grave and the point that the candlelight random event returns them to. The save remembers that this happened, so that a character who later logs out among
 * the smoke devils stays there.
 *
 * @author cbartram
 */
object ObservatoryMaze {

    private var Player.mazeMoved by Attr.boolean().persist("observatory_maze_moved")

    /**
     * Where [position] of a save from before the move lies now, or `null` if it is not in the maze. The two tiles north of
     * the old ladder are behind the stairs of the new maze, so they lead to the foot of those.
     */
    fun movedFrom(position: Position): Position? = when {
        position.x !in 2368..2431 || position.y !in 9408..9471 -> null
        position.x in 2419..2420 && position.y == 9462 -> Position(2356, 9396, position.z)
        else -> Position(position.x - 64, position.y - 64, position.z)
    }

    /**
     * Moves [plr] and the tiles that their save holds into the maze, unless their save was moved before.
     */
    fun follow(plr: Player) {
        if (plr.mazeMoved) {
            return
        }
        plr.mazeMoved = true
        movedFrom(plr.position)?.let { plr.move(it) }
        CandlelightRandomEvent.moveReturn(plr, ::movedFrom)
        plr.graveData?.let { grave ->
            movedFrom(Position(grave["x"].asInt, grave["y"].asInt, grave["z"].asInt))?.let { to ->
                plr.graveData = JsonObject().also { next ->
                    grave.entrySet().forEach { (key, value) -> next.add(key, value) }
                    next.addProperty("x", to.x)
                    next.addProperty("y", to.y)
                }
            }
        }
    }
}
