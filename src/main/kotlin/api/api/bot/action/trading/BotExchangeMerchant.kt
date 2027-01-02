package api.bot.action.trading

import api.attr.Attr
import api.bot.action.BotExchangeStock
import api.bot.action.BotItemSources
import api.bot.action.incomingAmount
import api.bot.isRealBot
import api.predef.*
import api.predef.ext.totalItemAmount
import engine.exchange.ExchangeEvent
import engine.exchange.ExchangeOffer
import engine.exchange.OfferType
import game.content.revenantCaves.AncientArtefact
import io.luna.Luna
import io.luna.game.model.World
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.def.ItemExchangeDefinition
import io.luna.game.model.def.WantedItemDefinition
import io.luna.game.model.item.Item
import io.luna.game.model.mob.attr.Attribute
import io.luna.game.model.mob.bot.Bot
import kotlin.math.floor

/**
 * How merchants trade on the Grand Exchange: they buy there and sell in the markets, where they get more.
 *
 * A merchant offers to buy an item of its specialty that it has sold by hand lately, for at most what it got for it less
 * its margin and the sales tax, never more than [GUIDE_PERCENT] percent of the guide price, nor more than a shop asks
 * that it can reach. One lot of it is as large as what it usually sells by hand, and takes at most one [CAPITAL_PART]th
 * of its capital. It does not buy more while some of what it bought is unsold, or while it has more of the item than a
 * lot anyway.
 *
 * What a merchant still has to sell of an item is one [Holding]: how many pieces, what they cost together, since when and
 * what has come in for them. A purchase adds pieces and their price, and a sale takes pieces off at their average cost.
 * The holding is over when none are left. Pieces that the merchant no longer has and did not sell, such as those that it
 * used, count as gone, which is neither a profit nor a loss.
 *
 * The pieces are stock like any other for the trades by hand, which go on without asking what they cost. What was not
 * sold by hand after about [HAND_MINUTES] minutes can go to the exchange too, for no less than it cost with the tax. A
 * merchant that lost coins on an item twice leaves it alone for [STOPPED_MILLIS], and sells what it has of it for what it
 * can get.
 *
 * Nothing here draws a random number or reads the order book.
 *
 * @author cbartram
 */
object BotExchangeMerchant {

    /** The most that a merchant bids, in percent of the guide price. */
    const val GUIDE_PERCENT = 95

    /** The part of its capital that a merchant has in one item at most. */
    const val CAPITAL_PART = 10

    /** For about how long a lot is only sold by hand, in minutes. */
    const val HAND_MINUTES = 6 * 60

    /** How long a merchant leaves an item alone after it lost coins on it twice. */
    const val STOPPED_MILLIS = 24 * 60 * 60_000L

    private const val COINS = 995
    private const val MOST_HOLDINGS = 64
    private const val MOST_REMEMBERED = 32

    private val holdings = Attr.string().persist("bot_merchant_stock")
    private val counted = Attr.string().persist("bot_merchant_counted")
    private val losses = Attr.string().persist("bot_merchant_losses")
    private val stops = Attr.string().persist("bot_merchant_stopped")

    /**
     * What a merchant has bought of an item on the exchange and still has to sell.
     *
     * @property pieces How many are left, and [cost] what those cost together.
     * @property since When the first of them was collected.
     * @property sold How many have been sold since then, [spent] what those cost and [brought] what they brought.
     * @property gone How many went another way.
     */
    data class Holding(val itemId: Int, val pieces: Int, val cost: Long, val since: Long, val sold: Int = 0,
                       val spent: Long = 0, val brought: Long = 0, val gone: Int = 0)

    fun trades(bot: Bot): Boolean = bot.isRealBot() && bot.preferences.isMerchant

    /** The offers to buy that a merchant can place now, the ones for the largest lots first. */
    fun bids(bot: Bot, most: Int, except: Set<Int>, now: Long, share: Double, minimum: Int,
             purchases: () -> List<WantedItemDefinition>): List<BotExchangeBuying.Bid> {
        if (most < 1) return emptyList()
        var coins = BotExchangeBuying.budget(bot, share)
        val market = bot.memory?.market
        if (coins < minimum || market == null) return emptyList()
        val specialty = BotMerchantSpecialty.forBot(bot)
        // An offer of either kind leaves its item out, and so does a lot that is not sold.
        val taken = BotExchangeStock.offers(bot).mapTo(HashSet()) { it.itemId }
        taken += except
        holdings(bot).forEach { taken += it.itemId }
        val candidates = market.soldItems().filter {
            it !in taken && it != COINS && it !in AncientArtefact.SELLABLE && specialty.accepts(it) &&
                ItemExchangeDefinition.canTrade(it) &&
                !stopped(bot, it, now) && !BotExchangeBuying.gaveUp(bot, it, now)
        }.sortedWith(compareByDescending<Int> { market.salePrice(it) * market.usualSaleQuantity(it) }.thenBy { it })
        if (candidates.isEmpty()) return emptyList()
        // What the merchant wants for itself is bought as before, not as stock.
        val personal = purchases().mapTo(HashSet()) { it.id }
        val capital = capital(bot)
        val bids = ArrayList<BotExchangeBuying.Bid>()
        for (id in candidates) {
            if (bids.size >= most || coins < minimum) break
            if (id in personal) continue
            val guide = bot.world.economy.peekPrice(id)
            val usual = market.usualSaleQuantity(id)
            if (guide < 1 || usual < 1) continue
            // Asking the shops is slow, so what it has plenty of is left out first.
            val held = bot.totalItemAmount(id)
            if (held > usual) continue
            val shop = BotExchangeBuying.shopPrice(bot, id, usual)
            val limit = ceiling(bot, id, guide, shop)
            val price = firstPrice(bot, id, guide, limit, shop)
            if (price < 1) continue
            val allowed = capital / CAPITAL_PART / price
            val lot = minOf(usual.toLong(), allowed, (bot.world.exchange?.leftToBuy(bot.username, id)
                ?: Int.MAX_VALUE).toLong())
            if (held > lot) continue
            var quantity = minOf(lot, allowed - held, coins / price).toInt()
            // Of an item without a source, only what is on sale now can be had.
            if (!BotItemSources.exists(bot.world, id)) {
                quantity = BotExchangeBook.onSale(bot, id, price.toLong(), quantity)?.quantity ?: 0
            }
            if (quantity < 1 || quantity.toLong() * price < minimum) continue
            bids += BotExchangeBuying.Bid(id, quantity, price, BotExchangeBuying.Want.STOCK, "stock$id",
                held + quantity, held, guide, shop, null)
            coins -= quantity.toLong() * price
        }
        return bids
    }

    /** The most that a merchant pays for one of an item, or 0 if it has not sold one by hand lately. */
    fun ceiling(bot: Bot, itemId: Int, guide: Long, shop: Long?): Long {
        val hand = (bot.memory?.market?.salePrice(itemId) ?: 0L).coerceAtMost(Int.MAX_VALUE.toLong())
        if (hand < 1) return 0
        val tax = bot.world.exchange?.saleTax(itemId, hand.toInt(), 1) ?: 0L
        val kept = floor((hand - tax) / (1.0 + BotMerchantProceeds.margin(bot))).toLong()
        return minOf(kept, guide * GUIDE_PERCENT / 100, shop?.let(BotExchangePricing::below) ?: Long.MAX_VALUE)
            .coerceAtLeast(0L)
    }

    /**
     * The first bid lies under [most], further the more patient the merchant is, and is where the last step led to if
     * its offer is being moved. 0 if no seller would take as little as the merchant can pay.
     */
    private fun firstPrice(bot: Bot, itemId: Int, guide: Long, most: Long, shop: Long?): Int {
        if (most < 1) return 0
        val wanted = BotExchangePricing.rememberedPrice(bot, OfferType.BUY, itemId, guide)
            ?: BotExchangePricing.at(most, -BotExchangePricing.SPREAD * BotExchangePricing.patience(bot, itemId))
        // No seller asks less than the steps of a sale lead to.
        val lowest = minOf(BotExchangePricing.lowest(guide), shop?.let(BotExchangePricing::below) ?: Long.MAX_VALUE)
        if (lowest > most) return 0
        return wanted.coerceIn(lowest, most).coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
    }

    /** Why a merchant no longer wants its offer to buy at [price], or `null`. */
    fun gone(bot: Bot, itemId: Int, price: Int, quantity: Int, now: Long): String? {
        if (stopped(bot, itemId, now)) return "it has lost coins on it twice lately"
        val most = ceiling(bot, itemId, bot.world.economy.peekPrice(itemId),
            BotExchangeBuying.shopPrice(bot, itemId, quantity))
        return if (price <= most) null else "it pays $most coins at most now, going by what it got by hand, " +
            "the guide price and the shops"
    }

    /** How many more of an item a merchant can buy at [price] before it has too much of its capital in it. */
    fun room(bot: Bot, itemId: Int, price: Int): Long = if (price < 1) 0 else
        (capital(bot) / CAPITAL_PART / price - bot.totalItemAmount(itemId) - bot.incomingAmount(itemId))
            .coerceAtLeast(0)

    /** The coins, goods and offers of a merchant, the goods at their guide price. */
    fun capital(bot: Bot): Long {
        var total = 0L
        fun add(id: Int, amount: Long) {
            if (amount <= 0) return
            total += if (id == COINS) amount else amount * BotMerchantValuation.peekGuide(bot.world, id)
        }
        for (item in bot.inventory.filterNotNull() + bot.bank.filterNotNull()) {
            val definition = ItemDefinition.ALL.get(item.id).orElse(null) ?: continue
            val id = definition.unnotedId.orElse(item.id)
            if (!item.isDynamic && (id == COINS || definition.isTradeable)) add(id, item.amount.toLong())
        }
        for (offer in BotExchangeStock.offers(bot)) {
            add(COINS, offer.heldCoins + offer.readyCoins)
            add(offer.itemId, offer.heldItems.toLong() + offer.readyItems)
        }
        return total
    }

    /**
     * What the merchant can offer to sell: the spare stock of its specialty. It keeps off the exchange as much of it as
     * it usually sells by hand at once, and on top of that what it bought that is still young, since a sale counts for
     * what was bought first.
     */
    fun offerable(bot: Bot, now: Long = System.currentTimeMillis()): List<BotTradeItem> {
        val specialty = BotMerchantSpecialty.forBot(bot)
        val market = bot.memory?.market
        val held = holdings(bot).associateBy { it.itemId }
        return BotTradeManager.computeSellItems(bot, BotTradePrice.EXACT, BotTradePurpose.SELL).mapNotNull {
            val id = it.item.id
            if (!specialty.accepts(id)) return@mapNotNull null
            val holding = held[id]
            val usual = (market?.usualSaleQuantity(id) ?: 0).toLong()
            val kept = when {
                holding == null -> usual
                now - holding.since < BotExchangePricing.waitMillis(bot, id, HAND_MINUTES) -> usual + holding.pieces
                // What could not be sold by hand in time is not kept for that any longer.
                else -> 0L
            }
            val quantity = minOf(it.item.amount.toLong(), bot.totalItemAmount(id) - kept).toInt()
            when {
                quantity < 1 -> null
                quantity == it.item.amount -> it
                else -> BotTradeItem(Item(id, quantity), it.price, it.purpose, bot)
            }
        }
    }

    /**
     * What one of the pieces that a merchant has to sell cost on average, or 0 if there is none or the merchant has
     * stopped with the item. A sale on the exchange brings at least this much after the tax.
     */
    fun unitCost(bot: Bot, itemId: Int, now: Long = System.currentTimeMillis()): Long {
        val holding = holding(bot, itemId) ?: return 0
        if (stopped(bot, itemId, now)) return 0
        val cost = (holding.cost + holding.pieces - 1) / holding.pieces
        // Armour stock is offered below what the shop asked for it, see [BotArmourStock].
        return if (itemId in BotArmourStock.kept(bot)) cost * (100 - BotArmourStock.LOSS) / 100 else cost
    }

    fun stopped(bot: Bot, itemId: Int, now: Long = System.currentTimeMillis()): Boolean =
        entries(bot, stops).any {
            it[0] == itemId.toString() && now - (it.getOrNull(1)?.toLongOrNull() ?: 0) < STOPPED_MILLIS
        }

    /**
     * Takes in what a merchant collects from an offer. For [engine.exchange.ExchangeService.addSavedListener]: a bot
     * is online when it collects, also for trades that happened while it was not.
     */
    fun heard(world: World, event: ExchangeEvent) {
        if (event !is ExchangeEvent.Collected) return
        val bot = world.playerMap[event.offer.account] as? Bot ?: return
        if (trades(bot)) collected(bot, event.offer)
    }

    /**
     * Counts what an offer has bought or sold since the last time that it was collected from. An offer is remembered
     * until nothing is left to collect of it, so that nothing counts twice.
     */
    fun collected(bot: Bot, offer: ExchangeOffer, now: Long = System.currentTimeMillis()) {
        val saved = entries(bot, counted)
        val entry = saved.find { it[0] == offer.id.toString() }
        val count = offer.filled - (entry?.getOrNull(1)?.toIntOrNull() ?: 0)
        val total = offer.coins - offer.tax
        val coins = total - (entry?.getOrNull(2)?.toLongOrNull() ?: 0)
        val others = saved.filter { it[0] != offer.id.toString() }
        store(bot, counted, if (offer.isDone) others else
            listOf(listOf(offer.id.toString(), offer.filled.toString(), total.toString())) + others)
        if (count < 1) return
        if (offer.type == OfferType.BUY) bought(bot, offer.itemId, count, coins, now)
        else sold(bot, offer.itemId, count, coins, "on the exchange", now)
    }

    /** Notes pieces that a merchant bought in a shop to offer on the exchange. */
    fun stocked(bot: Bot, itemId: Int, quantity: Int, coins: Long, now: Long = System.currentTimeMillis()) {
        if (quantity > 0) bought(bot, itemId, quantity, coins, now, "in a shop")
    }

    private fun bought(bot: Bot, itemId: Int, quantity: Int, coins: Long, now: Long, where: String = "on the exchange") {
        val old = holding(bot, itemId) ?: Holding(itemId, 0, 0, now)
        val holding = old.copy(pieces = old.pieces + quantity, cost = old.cost + coins)
        bot.log("Merchant stock: bought $quantity x ${name(itemId)} for $coins coins $where, and has " +
            "${holding.pieces} to sell that cost ${holding.cost}.")
        keep(bot, holding)
    }

    /** Notes a sale of an item. What of it was bought on the exchange takes its part of the cost with it. */
    fun sold(bot: Bot, itemId: Int, quantity: Int, coins: Long, where: String,
             now: Long = System.currentTimeMillis()) {
        val holding = holding(bot, itemId) ?: return
        val count = minOf(quantity, holding.pieces)
        if (count < 1) return
        val cost = holding.cost * count / holding.pieces
        val brought = coins * count / quantity
        bot.log("Merchant stock: sold $count x ${name(itemId)} $where for $brought coins, which cost $cost, " +
            "${(now - holding.since) / 60_000} minutes after it was bought.")
        close(bot, holding.copy(pieces = holding.pieces - count, cost = holding.cost - cost,
            sold = holding.sold + count, spent = holding.spent + cost, brought = holding.brought + brought), now)
    }

    /**
     * Writes off the pieces that the merchant no longer has, such as those that it used itself. Nothing is written off
     * while a sell offer of the item is in a slot, or one with items to collect: what it sold counts when it is
     * collected.
     */
    fun settle(bot: Bot, now: Long = System.currentTimeMillis()) {
        val busy = BotExchangeStock.offers(bot).filter { it.type == OfferType.SELL || it.readyItems > 0 }
            .mapTo(HashSet()) { it.itemId }
        for (holding in holdings(bot)) {
            if (holding.itemId in busy) continue
            val count = holding.pieces - bot.totalItemAmount(holding.itemId)
            if (count < 1) continue
            val cost = holding.cost * count / holding.pieces
            bot.log("Merchant stock: $count x ${name(holding.itemId)} are gone without a sale, which cost $cost.")
            close(bot, holding.copy(pieces = holding.pieces - count, cost = holding.cost - cost,
                gone = holding.gone + count), now)
        }
    }

    /** Keeps a holding with pieces left. One without is over: it is logged, and a loss on it counts once. */
    private fun close(bot: Bot, holding: Holding, now: Long) {
        if (holding.pieces > 0) {
            keep(bot, holding)
            return
        }
        save(bot, holdings(bot).filter { it.itemId != holding.itemId })
        BotArmourStock.closed(bot, holding.itemId)
        bot.log("Merchant stock: closed ${name(holding.itemId)}, having sold ${holding.sold} for " +
            "${holding.brought} coins which cost ${holding.spent}, with ${holding.gone} gone.")
        if (holding.sold < 1 || holding.brought >= holding.spent) return
        val saved = entries(bot, losses)
        val key = holding.itemId.toString()
        val count = (saved.find { it[0] == key }?.getOrNull(1)?.toIntOrNull() ?: 0) + 1
        val others = saved.filter { it[0] != key }
        if (count < 2) {
            store(bot, losses, listOf(listOf(key, count.toString())) + others)
        } else {
            store(bot, losses, others)
            store(bot, stops, listOf(listOf(key, now.toString())) + entries(bot, stops).filter { it[0] != key })
            bot.log("Merchant stock: lost coins on ${name(holding.itemId)} twice, so it leaves it alone for a day.")
        }
    }

    fun holding(bot: Bot, itemId: Int): Holding? = holdings(bot).find { it.itemId == itemId }

    /** Ends a holding without a sale or a loss, since the merchant keeps the piece for itself. */
    fun keptForSelf(bot: Bot, itemId: Int) {
        save(bot, holdings(bot).filter { it.itemId != itemId })
        BotArmourStock.closed(bot, itemId)
        bot.log("Merchant stock: keeps ${name(itemId)} for itself.")
    }

    /** What a merchant has bought and not sold. An entry that can not be read, or with no pieces, is left out. */
    fun holdings(bot: Bot): List<Holding> = entries(bot, holdings).mapNotNull {
        val numbers = it.mapNotNull(String::toLongOrNull)
        if (it.size != 8 || numbers.size != 8 || numbers[1] !in 1..Int.MAX_VALUE) return@mapNotNull null
        Holding(numbers[0].toInt(), numbers[1].toInt(), numbers[2], numbers[3], numbers[4].toInt(), numbers[5],
            numbers[6], numbers[7].toInt())
    }

    private fun keep(bot: Bot, holding: Holding) =
        save(bot, listOf(holding) + holdings(bot).filter { it.itemId != holding.itemId })

    private fun save(bot: Bot, saved: List<Holding>) {
        bot.attributes()[holdings] = saved.take(MOST_HOLDINGS).joinToString(";") {
            "${it.itemId},${it.pieces},${it.cost},${it.since},${it.sold},${it.spent},${it.brought},${it.gone}"
        }
    }

    private fun entries(bot: Bot, attr: Attribute<String>): List<List<String>> {
        val attributes = bot.attributes()
        if (!attributes.has(attr)) return emptyList()
        return attributes[attr].split(';').filter { it.isNotEmpty() }.map { it.split(',') }
    }

    private fun store(bot: Bot, attr: Attribute<String>, entries: List<List<String>>) {
        bot.attributes()[attr] = entries.take(MOST_REMEMBERED).joinToString(";") { it.joinToString(",") }
    }

    private fun name(itemId: Int): String = itemDef(itemId).name
}
