package game.bot.scripts.combat

import api.bot.script.recentEscape
import api.predef.*
import game.bot.scripts.combat.npc.LairTrips
import game.content.wildernessLairs.WildernessLair
import io.luna.game.model.Position
import io.luna.game.model.mob.bot.Bot

/**
 * Visits of PKers to the lairs of the Wilderness bosses. Now and then one of them looks for prey there, never two in the
 * same lair, so that the bosses still get killed.
 *
 * @author cbartram
 */
internal object LairHunts {

    /** How often a PKer picks a lair when it chooses where to go next. */
    const val CHANCE = 0.05

    /** The combat level of the weakest PKers that go. */
    const val LEAST_LEVEL = 80

    /** How long a PKer looks around in a lair, in ticks. */
    val STAY = 50..100

    /**
     * Returns where [bot] looks for prey in a lair, or `null` if it goes somewhere else.
     *
     * @param tempted Whether the bot thinks of the lairs at all this time.
     */
    fun destination(bot: Bot, tempted: Boolean = rand(CHANCE)): Position? {
        if (!tempted || bot.combatLevel < LEAST_LEVEL) return null
        return LairTrips.ZONES.filter { (zone, lair) ->
            LairTrips.entryBlocker(bot, zone) == null && bot.recentEscape?.avoids(zone.inside) != true && !isHunted(bot, lair)
        }.keys.randomOrNull()?.inside
    }

    private fun isHunted(bot: Bot, lair: WildernessLair): Boolean = world.players.any { other ->
        other !== bot && other is Bot && other.scriptStack.scripts.any { script ->
            script is PkBotScript && (other.position in lair.area || script.patrolDestination?.let { it in lair.area } == true)
        }
    }
}
