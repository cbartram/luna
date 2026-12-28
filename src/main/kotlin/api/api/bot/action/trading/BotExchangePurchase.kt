package api.bot.action.trading

import api.bot.action.BotActionHandler
import api.bot.action.BotExchangeResult
import api.bot.action.BotExchangeStock
import api.bot.action.trading.BotExchangeBuying.Bid
import api.bot.action.trading.BotExchangeBuying.Want
import api.predef.*
import api.predef.ext.*
import engine.exchange.ExchangeOffer
import engine.exchange.OfferState
import engine.exchange.OfferType
import io.luna.game.model.mob.bot.Bot
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

/**
 * Buys at the desks of the Grand Exchange what is on sale there now, for a bot that needs it at once: walk there, offer
 * for as much as there is, and take it to the bank.
 *
 * Nothing of it is left standing. What somebody else bought first is not waited for: the offer is ended, and the bot
 * looks elsewhere. The offer is remembered like any other of the bot, so when the bot is called away before the end,
 * a later visit ends it, and its goods arrive at the next bank.
 *
 * One of these is for one purchase. [paid] is right at every moment, also after the bot was called away.
 *
 * @author cbartram
 */
class BotExchangePurchase(private val bot: Bot, private val handler: BotActionHandler) {

    private var asked: Bid? = null
    private var placed: ExchangeOffer? = null

    /**
     * The coins that went into the purchase: what it cost, or all that the offer can cost while that is not known.
     */
    val paid: Long
        get() {
            val offer = placed ?: return asked?.let { bid ->
                // Cut off between the click and the answer, so the offer may be there.
                handler.exchange.offers().find {
                    it.type == OfferType.BUY && it.itemId == bid.itemId && it.price == bid.price &&
                        it.quantity == bid.quantity
                }?.let { it.coins + it.heldCoins }
            } ?: 0L
            val now = handler.exchange.offers().find { it.id == offer.id } ?: offer
            return now.coins + now.heldCoins
        }

    /**
     * Buys up to [quantity] of an item for at most [limit] each.
     *
     * @param coins The most that the bot spends in all.
     */
    suspend fun buy(itemId: Int, quantity: Int, limit: Long, coins: Long) {
        try {
            order(itemId, quantity, limit, coins)
        } finally {
            handler.exchange.close()
        }
    }

    /** If the bot can place an offer: a slot is free, or taken by a sale that it can end. */
    fun canPlace(): Boolean = BotExchangeSelling.freeSlots(bot) > 0 || leastSale() != null

    private suspend fun order(itemId: Int, quantity: Int, limit: Long, coins: Long) {
        if (!canPlace() || offerFor(itemId, quantity, limit, coins) == null) return
        // An order that was cut off is settled before another one is asked for.
        handler.exchange.settleSavedOrder()
        if (handler.exchange.open() != BotExchangeResult.Opened) return
        // Collected first, since it may be what the bot has come for, and since it frees slots.
        if (waiting()) collect()
        if (BotExchangeSelling.freeSlots(bot) < 1 && !clearSlot()) return
        // Looked up again, because others buy as well while the bot is on its way.
        val (amount, price) = offerFor(itemId, quantity, limit, coins) ?: run {
            bot.log("Grand Exchange: the ${itemDef(itemId).name} was gone at the desks.")
            return
        }
        val owned = bot.totalItemAmount(itemId)
        val bid = Bid(itemId, amount, price, Want.ACTIVITY, "now$itemId", owned + amount, owned,
            bot.world.economy.peekPrice(itemId), null, null)
        BotExchangeBuying.remember(bot, bid)
        asked = bid
        val offer = (handler.exchange.buy(itemId, amount, price) as? BotExchangeResult.Placed)?.offer
        if (offer == null) {
            // It is only forgotten when it is not there, since a later visit ends what is remembered.
            if (paid == 0L) BotExchangeBuying.forget(bot, bid)
            return
        }
        placed = offer
        repeat(ABORT_TRIES) { if (current(offer).state == OfferState.OPEN) handler.exchange.abort(offer.slot) }
        val bought = current(offer)
        placed = bought
        collect()
        bot.log("Grand Exchange: bought ${bought.filled} of $amount x ${itemDef(itemId).name} at once for " +
            "${bought.coins} coins, at $price each or less.")
    }

    private fun current(offer: ExchangeOffer): ExchangeOffer =
        handler.exchange.offers().find { it.id == offer.id } ?: offer

    /** The open sale of the bot that is worth the least, or `null`. */
    private fun leastSale(): ExchangeOffer? = BotExchangeStock.offers(bot)
        .filter { it.type == OfferType.SELL && it.state == OfferState.OPEN }.minByOrNull { it.remaining.toLong() * it.price }

    /** How many the bot can buy now, and the price that it offers for them, or `null`. */
    private fun offerFor(itemId: Int, quantity: Int, limit: Long, coins: Long): Pair<Int, Int>? {
        val depth = BotExchangeBook.onSale(bot, itemId, limit, quantity) ?: return null
        // The coins for all of them are taken at the highest price, and what is too much comes back. So a bot with few
        // coins can get more of them when it leaves out the dear ones.
        var amount = 0
        return depth.levels.map { level ->
            amount += level.quantity
            minOf(amount.toLong(), coins / level.price).toInt() to level.price
        }.filter { it.first > 0 }.maxWithOrNull(compareBy<Pair<Int, Int>> { it.first }.thenByDescending { it.second })
    }

    /** Ends the sale of the bot that is worth the least, so that there is a slot for what it needs now. */
    private suspend fun clearSlot(): Boolean {
        val sale = leastSale() ?: return false
        if (handler.exchange.abort(sale.slot) is BotExchangeResult.Failed) return false
        collect()
        return BotExchangeSelling.freeSlots(bot) > 0
    }

    private fun waiting(): Boolean = handler.exchange.offers().any { it.readyItems > 0 || it.readyCoins > 0 }

    /** Takes what is ready to the bank, once it is on the disk. */
    private suspend fun collect() {
        repeat(COLLECT_TRIES) {
            if (!waiting()) return
            if (handler.exchange.hasReady()) {
                handler.exchange.collect()
                return
            }
            delay(TICK)
        }
    }

    private companion object {

        /** How often it tries to end an offer that did not get everything. */
        const val ABORT_TRIES = 2

        /** How many ticks it waits for what it bought to be ready. */
        const val COLLECT_TRIES = 10
        val TICK = 600.milliseconds
    }
}
