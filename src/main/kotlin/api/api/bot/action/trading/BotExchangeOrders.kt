package api.bot.action.trading

import api.attr.Attr
import api.bot.action.BotExchangeStock
import api.predef.*
import api.predef.ext.*
import engine.bot.gear.BotItemTracker.Companion.itemTracker
import engine.exchange.OfferState
import engine.exchange.OfferType
import io.luna.game.model.mob.bot.Bot
import kotlin.time.Duration.Companion.minutes

/**
 * The work of a bot for open buy offers, and selling what it made, bought, gathered or hunted to them.
 *
 * A bot keeps one record for each item that it works for, from the choice of the work to the sale. It is saved with the
 * bot, and it does not depend on the commitment in [NativeOutputDemand], which only keeps other bots away. A record ends
 * once: with a sale, or given up, at the latest when its time is over. The log says when it starts and when it ends.
 *
 * @author cbartram
 */
object BotExchangeOrders {

    /** How long a bot that was short of coins counts as one. */
    private val SHORT_MILLIS = 30.minutes.inWholeMilliseconds

    private var Bot.shortOfCoinsUntil by Attr.long()

    /** How long a bot has to sell after the time of its work is over. */
    val SALE_MILLIS = 15.minutes.inWholeMilliseconds

    private val records = Attr.string().persist("bot_exchange_work")

    /** How long a bot buys nothing again that it bought for an offer and could not sell to it. */
    private val UNSOLD_MILLIS = 60.minutes.inWholeMilliseconds

    private val unsold = Attr.string().persist("bot_exchange_missed")

    private fun unsold(bot: Bot, now: Long): Map<Int, Long> = bot.attributes()[unsold].split(',').mapNotNull { entry ->
        val id = entry.substringBefore(':').toIntOrNull()
        val until = entry.substringAfter(':').toLongOrNull()
        if (id == null || until == null || until <= now) null else id to until
    }.toMap()

    /** Notes that goods which were bought for an offer did not get to it. */
    internal fun noteUnsold(bot: Bot, itemId: Int, now: Long = System.currentTimeMillis()) {
        val entries = unsold(bot, now) + (itemId to now + UNSOLD_MILLIS)
        bot.attributes()[unsold] = entries.entries.joinToString(",") { "${it.key}:${it.value}" }
    }

    fun unsoldLately(bot: Bot, itemId: Int, now: Long = System.currentTimeMillis()): Boolean =
        itemId in unsold(bot, now)

    private data class Record(val order: NativeOutputDemand.Order, val until: Long)

    private fun records(bot: Bot): List<Record> = bot.attributes()[records].split(',').mapNotNull { entry ->
        val fields = entry.split(':')
        if (fields.size != 4) null else Record(NativeOutputDemand.Order(fields[0].toIntOrNull() ?: return@mapNotNull null,
            fields[1].toIntOrNull() ?: return@mapNotNull null, fields[2].toIntOrNull() ?: return@mapNotNull null),
            fields[3].toLongOrNull() ?: return@mapNotNull null)
    }

    private fun save(bot: Bot, entries: List<Record>) {
        bot.attributes()[records] = entries.joinToString(",") {
            "${it.order.itemId}:${it.order.amount}:${it.order.price}:${it.until}"
        }
    }

    /** The work of the bot for offers of an item, or `null`. */
    internal fun work(bot: Bot, itemId: Int, now: Long = System.currentTimeMillis()): NativeOutputDemand.Order? {
        if (bot.world?.exchange == null) return null
        expire(bot, now)
        return records(bot).firstOrNull { it.order.itemId == itemId }?.order
    }

    /** Starts the work for offers of an item, or gives the running one more time. */
    internal fun begin(bot: Bot, order: NativeOutputDemand.Order, until: Long) {
        val old = work(bot, order.itemId)
        val entries = records(bot).filter { it.order.itemId != order.itemId }
        val record = records(bot).firstOrNull { it.order.itemId == order.itemId }
        save(bot, entries + Record(old ?: order, maxOf(until, record?.until ?: 0L)))
        if (old == null) {
            bot.log("Exchange order: starting work for ${order.amount} x ${name(order.itemId)} at " +
                "${order.price} coins.")
        }
    }

    private fun end(bot: Bot, itemId: Int): NativeOutputDemand.Order? {
        if (bot.world?.exchange == null) return null
        val entries = records(bot)
        val record = entries.firstOrNull { it.order.itemId == itemId } ?: return null
        save(bot, entries - record)
        return record.order
    }

    /** Gives up the work whose time is over. */
    internal fun expire(bot: Bot, now: Long = System.currentTimeMillis()) {
        if (bot.world?.exchange == null) return
        for (record in records(bot).filter { it.until <= now }) gaveUp(bot, record.order.itemId, NOT_DONE)
    }

    const val GONE = "the order is gone"
    const val PAYS_LESS = "it pays less now"
    const val NO_SLOT = "no free slot"
    const val NOT_DONE = "the work was not done"
    const val NOT_REACHED = "the desks were not reached"

    /**
     * The sale of goods to open buy offers on one visit to the desks.
     *
     * @param amount How many the bot got for this and still has to sell.
     * @param retained How many it owned before, which stay with it.
     * @param least What it has to get for one.
     * @param offered Hears how many were offered at which price, and how many of them sold at once.
     */
    class Sale(val itemId: Int, val amount: Int, val retained: Int, val least: Long, val boughtForIt: Boolean,
               val offered: (quantity: Int, price: Int, sold: Int) -> Unit) {

        /** If the bot got to the desks and looked for the offers. */
        var looked = false

        /** If the goods were offered. */
        var done = false
    }

    /**
     * Keeps what was just asked about the coins of a bot, so that it can be read without asking again. Nothing is kept
     * while the exchange is closed to the bot.
     */
    fun noteCoins(bot: Bot, short: Boolean, now: Long = System.currentTimeMillis()) {
        if (BotExchangeBook.open(bot)) bot.shortOfCoinsUntil = if (short) now + SHORT_MILLIS else 0L
    }

    fun shortOfCoins(bot: Bot, now: Long = System.currentTimeMillis()): Boolean = now < bot.shortOfCoinsUntil

    /**
     * What the bot can sell of goods of which it got [amount] for this, and owned [retained] before. What it bought for
     * the offer is free to sell, whatever it keeps of the item, and what it owned before stays. Of other goods it never
     * includes what it wears, its tools and reserves, or what [BotExchangeKeep] holds back.
     */
    fun spare(bot: Bot, itemId: Int, amount: Int, retained: Int, boughtForIt: Boolean = false): Int {
        if (boughtForIt) {
            return minOf(amount.toLong(), BotTradeManager.transferableAmount(bot, itemId).toLong() - retained)
                .coerceAtLeast(0L).toInt()
        }
        val note = itemDef(itemId).notedId.orElse(-1)
        val owned = bot.itemTracker.count(itemId).toLong() + if (note == -1) 0 else bot.itemTracker.count(note)
        return minOf(amount.toLong(), BotTradeManager.saleableAmount(bot, itemId).toLong(),
            BotTradeManager.transferableAmount(bot, itemId).toLong() - retained,
            owned - (BotExchangeKeep.reserve(bot)[itemId] ?: 0)).coerceAtLeast(0L).toInt()
    }

    /** The slots that the bot can offer in on a visit: the free ones, and those of offers that are over. */
    private fun openSlots(bot: Bot): Int = BotExchangeSelling.freeSlots(bot) +
        BotExchangeStock.offers(bot).count { it.state != OfferState.OPEN }

    /** How many items the bot works for. */
    internal fun held(bot: Bot, now: Long = System.currentTimeMillis()): Int {
        if (bot.world?.exchange == null) return 0
        expire(bot, now)
        return records(bot).size
    }

    /** If the bot has a slot for one more sale, beside those of the items that it works for already. */
    fun hasSlot(bot: Bot): Boolean = openSlots(bot) > held(bot)

    /** If the bot can place a sale of an item: it has a slot for it and no offer of its own to buy it. */
    fun canSell(bot: Bot, itemId: Int): Boolean = openSlots(bot) > 0 &&
        BotExchangeStock.offers(bot).none {
            it.itemId == itemId && it.type == OfferType.BUY && it.state == OfferState.OPEN
        }

    /** Ends the work for an item with a sale of [sold] of the [offered] items. */
    internal fun sold(bot: Bot, itemId: Int, offered: Int, sold: Int) {
        val order = end(bot, itemId) ?: return
        bot.log("Exchange order: sold $sold of ${maxOf(order.amount, offered)} x ${name(itemId)} to it at " +
            "${order.price} coins.")
    }

    /** Ends the work for an item without a sale. It is nothing if there is none. */
    @JvmStatic
    fun gaveUp(bot: Bot, itemId: Int, reason: String) {
        val order = end(bot, itemId) ?: return
        bot.log("Exchange order: gave up on ${order.amount} x ${name(itemId)} at ${order.price} coins, $reason.")
    }

    private fun name(itemId: Int): String = itemDef(itemId).name
}
