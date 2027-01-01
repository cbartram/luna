package api.bot.action.trading

import api.bot.action.BotExchangeStock
import engine.exchange.ExchangeDepth
import engine.exchange.OfferType
import io.luna.Luna
import io.luna.game.model.mob.bot.Bot

/**
 * What a bot sees of the standing offers of others on the Grand Exchange, the same way as a player who asks there what
 * something goes for. A bot looks before it sets off, so that it goes to the desks for what it can get there at once
 * and finds somebody to trade with by hand for the rest.
 *
 * Offers of a buyer and a seller only trade when their prices meet, and both ask for a little more than they need. So a
 * bot whose price is close to what somebody offers already takes that offer, see [saleMeeting] and [bidMeeting]. It
 * goes [BotExchangePricing.SPREAD] percent off the guide price for that, which is as far as a first price goes, or as
 * far as the next step of its own offer leads, and never below what else the goods would bring or above what else they
 * would cost.
 *
 * Nothing here draws a random number, and all of it is empty while the exchange is closed to the bot or `exchange.bot_share`
 * keeps bots away from it.
 *
 * @author cbartram
 */
object BotExchangeBook {

    /** If the exchange is where this bot trades first. */
    fun open(bot: Bot): Boolean = BotExchangeStock.usable(bot) && Luna.settings().exchange().botShare() > 0.0

    /**
     * What of [quantity] the bot can buy right now for at most [limit] each, or `null`. It leaves out what the bot can
     * not buy because of its buy limit.
     */
    fun onSale(bot: Bot, itemId: Int, limit: Long, quantity: Int): ExchangeDepth? {
        if (limit < 1 || quantity < 1 || !open(bot)) return null
        val exchange = bot.world.exchange ?: return null
        // Nearly every item that is looked up has nothing on sale, so the buy limit is only asked for the others.
        val depth = exchange.depth(itemId, OfferType.SELL, bot.username, limit, quantity) ?: return null
        val left = exchange.leftToBuy(bot.username, itemId) ?: return depth
        return if (left >= depth.quantity) depth
        else exchange.depth(itemId, OfferType.SELL, bot.username, limit, left)
    }

    /**
     * What of [quantity] the bot can sell right now for at least [least] each, or `null`.
     */
    fun wanted(bot: Bot, itemId: Int, least: Long, quantity: Int): ExchangeDepth? {
        if (quantity < 1 || !open(bot)) return null
        return bot.world.exchange?.depth(itemId, OfferType.BUY, bot.username, least.coerceAtLeast(1L), quantity)
    }

    /**
     * What is on sale of an item at about the guide price, at each price: what a bot that asks around for supplies
     * counts beside the stock of those who sell by hand.
     */
    fun supply(bot: Bot, itemId: Int, quantity: Int = Int.MAX_VALUE): List<ExchangeDepth.Level> {
        if (!open(bot)) return emptyList()
        val guide = bot.world.economy.peekPrice(itemId)
        return if (guide < 1) emptyList() else onSale(bot, itemId, most(bot, itemId, guide), quantity)?.levels.orEmpty()
    }

    /**
     * The price below [price] at which standing offers take at least half of a lot, or `null` if there are none or the
     * bot does not go so low. They pay what they bid, so the bot never gets less than this.
     */
    fun saleMeeting(bot: Bot, itemId: Int, guide: Long, price: Int, quantity: Int, next: Long = price.toLong()): Int? {
        val least = maxOf(minOf(least(bot, itemId, guide), next), BotExchangePricing.saleFloor(bot, itemId), 1L)
        if (guide < 1 || least >= price) return null
        return BotExchangeRules.meetsBuyer(wanted(bot, itemId, least, quantity), price.toLong(), quantity)
    }

    /**
     * The price above [price] at which standing offers sell at least half of what a bot wants, or `null` if there are
     * none or they ask more than the bot pays. It pays what each of them asks, so it never pays more than this.
     *
     * @param ceiling The most that the bot pays for one, whatever is on sale.
     * @param next What its offer moves to now, which it also pays to have the goods at once.
     */
    fun bidMeeting(bot: Bot, itemId: Int, guide: Long, price: Int, ceiling: Long, quantity: Int,
                   next: Long = price.toLong()): Int? {
        val most = minOf(maxOf(most(bot, itemId, guide), next), ceiling, BotExchangeRules.mostBid(guide))
        if (guide < 1 || most <= price) return null
        return BotExchangeRules.meetsSeller(onSale(bot, itemId, most, quantity), price.toLong(), quantity)
    }

    /** The least that a bot takes for one of an item to sell it at once. */
    fun least(bot: Bot, itemId: Int, guide: Long): Long =
        maxOf(BotExchangePricing.within(bot, itemId, guide, BotExchangePricing.at(guide, -SPREAD)),
            BotExchangePricing.saleFloor(bot, itemId), 1L)

    /** The most that a bot pays for one of an item to have it at once, going by the guide price alone. */
    fun most(bot: Bot, itemId: Int, guide: Long): Long =
        BotExchangePricing.within(bot, itemId, guide, BotExchangePricing.at(guide, SPREAD))

    private const val SPREAD = BotExchangePricing.SPREAD.toDouble()
}
