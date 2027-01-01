package api.bot.action.trading

import api.attr.Attr
import api.attr.getValue
import api.attr.setValue
import api.bot.action.stockIdFor
import api.bot.action.BotExchangeStock
import api.bot.isRealBot
import api.predef.*
import api.predef.ext.totalItemAmount
import engine.exchange.OfferState
import engine.exchange.OfferType
import io.luna.game.model.World
import io.luna.game.model.item.shop.Currency
import io.luna.game.model.item.shop.Shop
import io.luna.game.model.mob.bot.Bot
import java.util.WeakHashMap

/**
 * Keeps a few pieces of rune and adamant armour on sale at the Grand Exchange. A merchant buys one piece at a time in a
 * shop that it can reach and offers it, whether or not somebody has asked for it, while fewer than [ON_SALE] of that
 * piece are on sale or waiting for a buyer with a merchant, so that shops are only asked for what somebody takes. No
 * shop is emptied. The merchant spends none of the coins that it saves for its own goal and does not stock the piece
 * that is that goal. What it has stocked is not there for High Alchemy.
 *
 * A merchant asks what a bot bids at most: a little less than the shop asks, and no more than the price steps reach
 * above the guide price. It takes a loss of at most [LOSS] percent of what it paid, after the sales tax, and never asks
 * less than a shop or High Alchemy brings. As pieces sell, the guide price moves towards the shop price and the loss
 * gets smaller.
 *
 * All of it is used on the game thread only.
 *
 * @author cbartram
 */
object BotArmourStock {

    /** Bodies, legs, helms and shields of both metals. Those that no shop sells are never stocked. */
    val PIECES = listOf(
        1127, 1079, 1093, 1113, 1163, 1147, 1201, 1185,
        1123, 1073, 1091, 1111, 1161, 1145, 1199, 1183
    )

    /** How many of a piece are wanted on sale. */
    const val ON_SALE = 3

    /** The most that a merchant loses on a piece, in percent of what it paid. */
    const val LOSS = 10

    /** The part of its coins that a merchant spends on one piece at most, in percent. */
    private const val SPEND = 75

    private const val TRIP_MILLIS = 30 * 60_000L

    /** How soon a merchant looks again when the way to a shop was not known yet. */
    private const val ROUTING_MILLIS = 60_000L

    /** How long a piece that a merchant is fetching counts as on sale. */
    private const val FETCH_MILLIS = 10 * 60_000L

    private var Bot.nextArmourTrip by Attr.long()

    /** The pieces that a merchant has bought in a shop to offer, as a list of ids. */
    private var Bot.stockedPieces by Attr.string().persist("bot_armour_stock")

    /** Who fetches what, and until when it counts. */
    private val fetching = WeakHashMap<World, MutableMap<Pair<String, Int>, Long>>()

    /**
     * One piece that a merchant offers for [price]. With a [shop] it buys the piece there for about [cost] first,
     * without one it has the piece already.
     */
    data class Pick(val itemId: Int, val price: Int, val guide: Long, val shop: Shop? = null, val stockId: Int = 0,
                    val cost: Int = 0, val quantity: Int = 1)

    /** If it is time for the bot to look for armour to put on sale again. */
    fun due(bot: Bot, now: Long = System.currentTimeMillis()): Boolean = now >= bot.nextArmourTrip

    /**
     * What the merchant puts on sale now, or `null`. A piece that it has from an earlier trip goes first. Asking again
     * within half an hour of a look gives `null`, or within a minute if the way to a shop was not known yet.
     */
    fun pick(bot: Bot, now: Long = System.currentTimeMillis()): Pick? {
        if (!bot.isRealBot() || !BotExchangeMerchant.trades(bot) || !BotExchangeBook.open(bot) ||
            now < bot.nextArmourTrip || BotExchangeSelling.freeSlots(bot) <= BotExchangeOrders.held(bot)) return null
        bot.nextArmourTrip = now + TRIP_MILLIS
        val listed = BotExchangeStock.offers(bot).filter { it.state == OfferState.OPEN }.mapTo(HashSet()) { it.itemId }
        // What nobody bought is left off for a while, like any other goods.
        val unsold = BotExchangeBuying.unsold(bot, now)
        val goal = BotSavingGoal.current(bot)
        val open = PIECES.filter {
            it != goal?.itemId && it !in listed && it !in unsold && !BotExchangeMerchant.stopped(bot, it, now)
        }
        // A piece that did not sell and that the merchant keeps to wear is its own from then on.
        for (id in kept(bot).keys) {
            if (id !in listed && bot.totalItemAmount(id) > 0 && BotTradeManager.saleableAmount(bot, id) == 0) {
                BotExchangeMerchant.keptForSelf(bot, id)
            }
        }
        // Only what came from a shop is stock. A piece that the merchant wears or keeps to wear is not on the shelf.
        for ((id, pieces) in kept(bot)) {
            val owned = minOf(pieces, BotTradeManager.saleableAmount(bot, id))
            if (id !in open || owned < 1) continue
            val price = price(bot, id) ?: continue
            return Pick(id, price.first, price.second, quantity = owned)
        }
        val budget = budget(bot)
        // Each merchant starts at another piece, so that they do not all go for the same one.
        val start = Math.floorMod(bot.usernameHash + now / TRIP_MILLIS, PIECES.size.toLong()).toInt()
        for (offset in PIECES.indices) {
            val id = PIECES[(start + offset) % PIECES.size]
            if (id !in open || bot.totalItemAmount(id) > 0) continue
            val price = price(bot, id) ?: continue
            val quote = quote(bot, id) ?: continue
            val cost = quote.second
            if (cost > budget || !covers(bot, id, price.first, cost) || onSale(bot, id, now) >= ON_SALE) continue
            fetching.getOrPut(bot.world) { HashMap() }[bot.username to id] = now + FETCH_MILLIS
            return Pick(id, price.first, price.second, quote.first, quote.first.stockIdFor(id), cost)
        }
        // A shop does not count as reachable until the route planner has answered.
        if (bot.actionHandler.shop.routing()) bot.nextArmourTrip = now + ROUTING_MILLIS
        return null
    }

    /** The merchant no longer fetches this piece: it is on sale, or the trip did not work out. */
    fun done(bot: Bot, itemId: Int) {
        fetching[bot.world]?.remove(bot.username to itemId)
    }

    /** Notes a piece that a merchant has bought in a shop to offer. */
    fun bought(bot: Bot, itemId: Int, quantity: Int, coins: Long) {
        BotExchangeMerchant.stocked(bot, itemId, quantity, coins)
        bot.stockedPieces = (stockedIds(bot) + itemId).joinToString(",")
    }

    /** Forgets that a piece came from a shop, once the merchant has none of it left to sell. */
    fun closed(bot: Bot, itemId: Int) {
        val ids = stockedIds(bot)
        if (itemId in ids) bot.stockedPieces = (ids - itemId).joinToString(",")
    }

    /** How many of each piece a merchant still has to sell of what it bought in shops. */
    fun kept(bot: Bot): Map<Int, Int> {
        val ids = stockedIds(bot)
        if (ids.isEmpty()) return emptyMap()
        return BotExchangeMerchant.holdings(bot).filter { it.itemId in ids }.associate { it.itemId to it.pieces }
    }

    private fun stockedIds(bot: Bot): Set<Int> =
        bot.stockedPieces.split(',').mapNotNullTo(LinkedHashSet()) { it.toIntOrNull() }

    /** What one of a piece costs in the shop now if it can be bought there without emptying it, or `null`. */
    fun cost(shop: Shop, stockId: Int): Int? {
        val slot = shop.items.computeIndexForId(stockId)
        if (slot < 0 || shop.items[slot]?.isDynamic != false ||
            BotShopResale.available(shop.originalStock(slot), shop.items.computeAmountForIndex(slot)) < 1) return null
        return shop.computeBuyValue(stockId, 1).orElse(0).takeIf { it > 0 }
    }

    private fun onSale(bot: Bot, itemId: Int, now: Long): Int {
        val promised = fetching[bot.world]?.let { leases ->
            leases.values.removeIf { it <= now }
            leases.keys.count { it.second == itemId }
        } ?: 0
        val depth = bot.world.exchange?.depth(itemId, OfferType.SELL, "", Int.MAX_VALUE.toLong())
        // What a merchant can still spare after nobody bought it counts, so that no other one buys more of it.
        val waiting = bot.world.playerMap.values.sumOf {
            val pieces = if (it is Bot) kept(it)[itemId] ?: 0 else 0
            if (pieces > 0) minOf(pieces, BotTradeManager.saleableAmount(it as Bot, itemId)) else 0
        }
        return promised + (depth?.quantity ?: 0) + waiting
    }

    /**
     * What a merchant asks for a piece and its guide price, or `null` without a guide price or a shop that asks one, and
     * when the least that the bot takes for it is more than that, see [BotExchangePricing.saleFloor].
     */
    private fun price(bot: Bot, itemId: Int): Pair<Int, Long>? {
        val guide = bot.world.economy.peekPrice(itemId)
        val shop = BotExchangePricing.shopAsks(bot, itemId)
        if (guide < 1 || shop == null) return null
        // Stock is not brought for more than a little over the guide, however far the steps of an offer can go.
        val most = BotExchangePricing.within(bot, itemId, guide, BotExchangePricing.highest(guide))
        val price = minOf(BotExchangePricing.below(shop), most)
        if (BotExchangePricing.saleFloor(bot, itemId) > price) return null
        return price.coerceAtMost(Int.MAX_VALUE.toLong()).toInt() to guide
    }

    /** If a sale at [price] brings back all but [LOSS] percent of [cost] after the sales tax. */
    fun covers(bot: Bot, itemId: Int, price: Int, cost: Int): Boolean {
        val tax = bot.world.exchange?.saleTax(itemId, price, 1) ?: 0L
        return (price - tax.toLong()) * 100L >= cost * (100L - LOSS)
    }

    /** What the bot may spend on stock now: a part of its coins, and none of what it saves for its goal. */
    fun budget(bot: Bot): Long {
        val coins = bot.inventory.computeNonDynamicAmountForId(Currency.COINS.id).toLong() +
            bot.bank.computeNonDynamicAmountForId(Currency.COINS.id)
        // A saving goal keeps its price, or three quarters of the coins while they do not reach it.
        val saved = BotSavingGoal.current(bot)?.let { minOf(it.price, coins - coins / 4) } ?: 0L
        return minOf(coins * SPEND / 100, coins - saved)
    }

    /** The cheapest shop with a piece to spare that the bot has a way to, and what it asks. */
    private fun quote(bot: Bot, itemId: Int): Pair<Shop, Int>? =
        bot.world.shops.catalogueSources(itemId)
            .filter { it.currency == Currency.COINS && !it.isGeneralStore }
            .mapNotNull { shop -> cost(shop, shop.stockIdFor(itemId))?.let { shop to it } }
            .sortedBy { it.second }
            .firstOrNull { bot.actionHandler.shop.routed(it.first) }
}
