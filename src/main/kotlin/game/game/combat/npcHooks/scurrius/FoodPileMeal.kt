package game.combat.npcHooks.scurrius

import api.attr.Attr
import api.attr.getValue
import api.attr.setValue
import api.predef.*
import api.predef.ext.*
import game.player.Sound
import game.player.command.CommandInput
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.block.Animation
import io.luna.game.model.mob.interact.InteractionPolicy
import io.luna.game.model.mob.interact.InteractionType

/**
 * What players get from the piles of food in the lair of [Scurrius]: all of their hitpoints, once in a while. The wait is
 * for all piles together, and goes on while a player is offline.
 *
 * @author cbartram
 */
object FoodPileMeal {

    /**
     * How long players wait between two meals, in milliseconds.
     */
    const val COOLDOWN = 5 * 60_000L

    /**
     * How close players have to be. A pile is four objects in a square, and the ones at its back can only be reached over
     * those at its front.
     */
    val REACH = InteractionPolicy(InteractionType.DISTANCE, 2)

    private val EAT = Animation(829)

    /**
     * When this player last ate from a pile, in epoch milliseconds.
     */
    private var Player.lastPileMeal by Attr.long().persist("scurrius_food_pile_at")

    /**
     * Returns how long somebody who last ate at [last] still has to wait at [now], or `0` if they can eat. A meal in the
     * future means that the clock was set back since.
     */
    fun wait(last: Long, now: Long): Long {
        val elapsed = now - last
        return if (elapsed in 0 until COOLDOWN) COOLDOWN - elapsed else 0
    }

    /**
     * Whether [plr] can eat from a pile now, as far as the wait goes.
     */
    fun ready(plr: Player): Boolean = wait(plr.lastPileMeal, System.currentTimeMillis()) == 0L

    /**
     * Lets [plr] eat from a pile. A player who has all hitpoints keeps the meal for later.
     */
    fun eat(plr: Player) {
        val hitpoints = plr.hitpoints
        if (!plr.isAlive) return
        if (hitpoints.level >= hitpoints.staticLevel) {
            plr.sendMessage("You already have full hitpoints.")
            return
        }
        val now = System.currentTimeMillis()
        val wait = wait(plr.lastPileMeal, now)
        if (wait > 0) {
            plr.sendMessage("You can eat from the food pile again in ${CommandInput.duration(wait)}.")
            return
        }
        plr.lastPileMeal = now
        plr.animation(EAT)
        plr.playSound(Sound.EAT)
        hitpoints.level = hitpoints.staticLevel
        plr.sendMessage("You eat some of the food. It restores all of your hitpoints.")
    }
}
