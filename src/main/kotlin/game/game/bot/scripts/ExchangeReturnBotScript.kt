package game.bot.scripts

import api.bot.action.BotExchangeGoods
import api.bot.script.DynamicBotScript
import io.luna.game.model.mob.bot.Bot
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.minutes

/**
 * Takes what a visit to the Grand Exchange left in the inventory back to a bank, see [ExchangeReturnReflexScript].
 *
 * @author cbartram
 */
class ExchangeReturnBotScript(bot: Bot) : DynamicBotScript(bot) {

    override suspend fun run(): Boolean {
        val back = withTimeoutOrNull(3.minutes) { BotExchangeGoods.putBack(bot, handler) } == true
        if (back) bot.log("Grand Exchange: put the goods of a visit back into the bank.") else {
            bot.log("Grand Exchange: the goods of a visit did not get into a bank.")
            BotExchangeGoods.failedToPutBack(bot)
        }
        return true
    }
}
