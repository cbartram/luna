package api.bot.action.trading

import api.bot.action.BotExchangeStock
import engine.exchange.OfferState
import engine.exchange.OfferType
import io.luna.game.model.def.WantedItemDefinition
import io.luna.game.model.mob.bot.Bot

/**
 * Keeps merchant decisions on native ownership and untaxed player trades in the public server.
 *
 * @author lare96
 */
internal object BotMerchantMarket {
    fun personalTargets(bot: Bot): List<WantedItemDefinition> = BotTradeIntentions.purchases(bot)
    fun available(bot: Bot): Boolean = false
    fun busy(bot: Bot): Boolean = false
    /** What the offers of a merchant on the Grand Exchange hold, ask for and have waiting. */
    fun positions(bot: Bot): List<BotMerchantCapital.Position> {
        if (!BotExchangeStock.usable(bot) || !bot.preferences.isMerchant) return emptyList()
        return BotExchangeStock.offers(bot).map {
            val asked = if (it.type == OfferType.BUY && it.state == OfferState.OPEN) it.remaining else 0
            BotMerchantCapital.Position(it.itemId, it.heldItems.toLong() + it.readyItems, asked.toLong(),
                it.price.toLong(), it.readyCoins)
        }
    }
    fun fundedNet(bot: Bot, id: Int, quantity: Int): Long = 0L
}
