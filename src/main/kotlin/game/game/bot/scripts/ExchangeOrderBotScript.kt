package game.bot.scripts

import api.bot.action.BotExchangeResult
import api.bot.script.DynamicBotScript
import api.bot.zone.SubZone
import api.predef.*
import io.luna.game.model.Position
import io.luna.game.model.mob.bot.Bot

/**
 * Makes a bot do one thing on the Grand Exchange, for `::gebot`. It is not saved.
 *
 * A script that is paused, as for a fight, runs again from its start. The handler then finds what it placed and places
 * nothing a second time.
 *
 * @author cbartram
 */
class ExchangeOrderBotScript(bot: Bot, private val order: Order, private val done: (String) -> Unit) :
    DynamicBotScript(bot) {

    /** What the bot is told to do. */
    sealed interface Order {
        data class Buy(val itemId: Int, val quantity: Int, val price: Int) : Order
        data class Sell(val itemId: Int, val quantity: Int, val price: Int) : Order

        /** The slot is counted from 0. */
        data class Abort(val slot: Int) : Order

        /** Collects at a clerk. */
        object Collect : Order

        /** Uses the bank nearest to [near], where the bot collects by itself. */
        data class Bank(val near: Position?) : Order
    }

    override suspend fun run(): Boolean {
        val exchange = handler.exchange
        val result = when (order) {
            is Order.Buy -> exchange.buy(order.itemId, order.quantity, order.price)
            is Order.Sell -> exchange.sell(order.itemId, order.quantity, order.price)

            is Order.Abort -> exchange.abort(order.slot)
            Order.Collect -> exchange.collect()
            is Order.Bank -> {
                if (order.near != null && !handler.webWalkTo(order.near, radius = 8)) {
                    done("no path to ${order.near}")
                    return true
                }
                val opened = handler.banking.travelToBankOpen()
                bot.overlays.closeWindows()
                done(if (opened) "used a bank at ${bot.position.x},${bot.position.y}" else "no bank")
                return true
            }
        }
        done(describe(result))
        return true
    }

    private fun describe(result: BotExchangeResult): String = when (result) {
        BotExchangeResult.Opened -> "opened"
        is BotExchangeResult.Placed -> "placed in slot ${result.offer.slot + 1}, ${result.offer.filled} done"
        is BotExchangeResult.Aborted -> "aborted slot ${result.offer.slot + 1}"
        is BotExchangeResult.Finished -> "slot ${result.offer.slot + 1} had finished"
        is BotExchangeResult.Collected -> "collected ${result.items}"
        is BotExchangeResult.Failed -> "failed: ${result.reason.name} ${result.refusal?.name.orEmpty()}".trim()
    }
}
