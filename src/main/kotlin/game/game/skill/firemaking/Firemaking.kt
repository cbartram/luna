package game.skill.firemaking

import api.predef.*
import game.skill.Skills
import io.luna.Luna
import io.luna.game.model.mob.Player

/**
 * Holds constants and useful global functions related to Firemaking.
 *
 * @author lare96
 */
object Firemaking {

    /**
     * The tinderbox item ID.
     */
    const val TINDERBOX = 590

    /**
     * The fire object ID.
     */
    const val FIRE_OBJECT = 2732

    /**
     * The ashes item ID.
     */
    const val ASHES = 592

    /**
     * Jagex have stated that log type does not have an effect on burn times, so we use a random time between 45s
     * and 2m.
     */
    val BURN_TIME = 75..200

    /**
     * The chance to light a log on each tick. It is the same for every kind of log and is certain from level 43.
     * The wiki's Firemaking page gives 65/256 at level 1 and 513/256 at level 99, and the success rate formula adds
     * one to each of these two bounds.
     */
    val LIGHT_CHANCE = 64 to 512

    /**
     * Computes the amount of ticks required to light a log.
     */
    fun computeLightDelay(plr: Player): Int {
        val max = Luna.settings().skills().maxFiremakingLightTicks()
        var ticks = 1
        repeat(max) { // Loop until successful. User-defined maximum light duration.
            if (Skills.success(LIGHT_CHANCE, plr.firemaking.level)) {
                return ticks
            }
            ticks++
        }
        return ticks.coerceAtMost(max)
    }
}