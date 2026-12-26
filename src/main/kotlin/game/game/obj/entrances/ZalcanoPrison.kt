package game.obj.entrances

import api.predef.*
import io.luna.game.model.area.Area
import io.luna.game.model.mob.Player

/**
 * The prison of Zalcano. A platform in Prifddinas leads to the room before it, see [Entrance.ZALCANO_PRISON_IN], and a
 * barrier leads on to her.
 *
 * @author cbartram
 */
object ZalcanoPrison {

    /**
     * The part of the prison behind the barrier.
     */
    val AREA: Area = Area.of(3022, 6037, 3045, 6061, 0)

    /**
     * Tells [plr] how many players are behind the barrier.
     */
    fun peek(plr: Player) = plr.sendMessage(peekMessage(world.players.count { AREA.contains(it.position) }))

    /**
     * Returns what a player sees who peeks into the prison with [players] in it.
     */
    fun peekMessage(players: Int) = when (players) {
        0 -> "You peek through the barrier. Nobody is inside."
        1 -> "You peek through the barrier and see 1 adventurer inside."
        else -> "You peek through the barrier and see $players adventurers inside."
    }
}
