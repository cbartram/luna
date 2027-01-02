package api.bot.boss

import api.bot.Suspendable.waitFor
import api.predef.ext.contains
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.combat.CombatAction
import kotlin.time.Duration.Companion.seconds

/**
 * How a bot attacks a boss that it sees. It clicks on him right away, as players do, and the click walks the last tiles. An
 * ordinary interaction plans a walk on the web first, which takes about three ticks even for two tiles.
 *
 * @author cbartram
 */
internal object BossClick {

    /**
     * Starts to attack [foe], unless [bot] does already.
     *
     * @param stop Ends the wait for the first tick of the attack, such as when the bot has to step aside.
     * @return Whether the bot attacks [foe] now.
     */
    suspend fun attack(bot: Bot, foe: Npc, stop: () -> Boolean): Boolean {
        if (isAttacking(bot, foe)) return true
        bot.output.sendNpcInteraction(3, foe)
        waitFor(1.seconds) { isAttacking(bot, foe) || stop() }
        return isAttacking(bot, foe)
    }

    /**
     * Whether [bot] goes on attacking [foe] by itself. The target alone does not tell, because a click on a prayer or a potion
     * can end the attack and leave the target.
     */
    fun isAttacking(bot: Bot, foe: Npc): Boolean = bot.combat.target === foe && bot.actions.contains(CombatAction::class)
}
