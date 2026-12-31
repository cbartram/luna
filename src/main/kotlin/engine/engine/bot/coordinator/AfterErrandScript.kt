package engine.bot.coordinator

import api.bot.script.BotScript
import api.bot.script.DynamicBotScript
import game.bot.scripts.LogoutBotScript
import io.luna.game.model.mob.bot.Bot

/**
 * Waits behind a gear errand on the script stack and then starts the activity the errand was run for. The
 * activity is planned only now, with the gear, coins and supplies the bot has after the errand. The errand and
 * the activity are one session, because the brain is asked again only once the stack is empty.
 *
 * It is not saved, so a bot that logs out during the errand makes a new choice when it returns.
 *
 * @author cbartram
 */
class AfterErrandScript(bot: Bot, private val start: (BotScript?) -> Unit) : DynamicBotScript(bot) {

    override suspend fun run(): Boolean {
        // A logout queued during the errand ends the session, so nothing is planned behind it.
        if (bot.scriptStack.scripts.none { it is LogoutBotScript }) start(this)
        return true
    }

    companion object {

        /**
         * Pushes [errand] with [start] waiting behind it, or runs [start] now when there is no errand.
         * [start] is given the script that asks from the stack, or `null` when it runs at once.
         */
        fun startAfter(bot: Bot, errand: BotScript?, start: (BotScript?) -> Unit) {
            if (errand == null) {
                start(null)
                return
            }
            bot.scriptStack.push(errand)
            bot.scriptStack.push(AfterErrandScript(bot, start))
        }
    }
}
