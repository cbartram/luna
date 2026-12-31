package api.bot.action.trading

import api.bot.script.ProductionSaleGuard
import engine.exchange.ExchangeBid
import engine.exchange.ExchangeDepth
import engine.exchange.OfferState
import engine.exchange.OfferType
import game.content.bankPin.bankPin
import game.bot.scripts.trading.TradeBotScript
import io.luna.Luna
import io.luna.game.model.World
import io.luna.game.model.mob.bot.Bot
import java.util.TreeSet
import java.util.WeakHashMap

/**
 * Counts bounded native buying visits and the open buy offers of the Grand Exchange, and shares unlisted commitments
 * across profitable activities. Prepared traders still revalidate the actual payment and stock through the existing
 * trade screens.
 *
 * The exchange counts only for a bot that the exchange is open to and that [takesPart] in this work, and only offers
 * that pay at least [floor]. The offers of the bot itself never count. All of it is used on the game thread only.
 *
 * @author lare96
 */
internal object NativeOutputDemand {
    private const val MAX_TRADERS = 32
    private const val MAX_LEASES = 16_384
    private const val MAX_OUTPUTS = 64
    private const val EXPIRATIONS_PER_CHECK = 32

    /**
     * The cumulative native demand available at or above this unit price.
     *
     * @author lare96
     */
    data class Depth(val quantity: Int, val unitPrice: Long)

    /**
     * What a commitment does for open buy offers of the exchange.
     */
    data class Order(val itemId: Int, val amount: Int, val price: Int)

    /**
     * One finite account's unlisted output, handed between the work and sale scripts.
     *
     * @author lare96
     */
    private data class Lease(val world: World, val owner: String, val identity: String,
                             val quantities: Map<Int, Long>, val deadline: Long,
                             val desk: Map<Int, Long>)

    /**
     * One tick's indicative price index, derived from the prepared trading visits.
     *
     * @author lare96
     */
    private data class CandidateSnapshot(val tick: Long, val prices: Map<Int, Long>)

    /**
     * One tick's buy offers of the exchange.
     */
    private data class BidSnapshot(val tick: Long, val bids: Map<Int, ExchangeBid>)

    /**
     * What the exchange pays for one item to one bot.
     */
    data class Bid(val price: Int, val quantity: Long)

    private val leases = HashMap<String, Lease>()
    private val pressure = HashMap<World, MutableMap<Int, Long>>()
    /** The part of the commitments that is for offers of the exchange. */
    private val deskPressure = HashMap<World, MutableMap<Int, Long>>()
    private val deadlines = TreeSet<Lease>(compareBy<Lease> { it.deadline }.thenBy { it.identity })
    private val candidates = WeakHashMap<World, CandidateSnapshot>()
    private val bidSnapshots = WeakHashMap<World, BidSnapshot>()

    fun traders(bot: Bot): Sequence<TradeBotScript> = traders(bot.world, bot)

    fun traders(world: World, excluding: Bot? = null): Sequence<TradeBotScript> = BotMarketplace.entries.asSequence()
        .flatMap { it.tradingSessions().asSequence() }.filterIsInstance<TradeBotScript>()
        .filter { it.bot !== excluding && it.bot.world === world }.take(MAX_TRADERS)

    fun candidateIds(world: World): List<Int> = candidatePrices(world).keys.toList()

    fun peakPrice(world: World, id: Int): Long = candidatePrices(world)[id] ?: 0L

    /** The items that somebody pays for: those of hand traders, then those of the exchange. */
    fun candidateIds(bot: Bot): List<Int> {
        val exchange = exchangeBids(bot)
        val hand = candidateIds(bot.world)
        return if (exchange.isEmpty()) hand else (hand + exchange.keys).distinct()
    }

    /** What the offers of others on the exchange pay to this bot, by item. */
    fun exchangeBids(bot: Bot): Map<Int, Bid> {
        if (!BotExchangeBook.open(bot) || !takesPart(bot)) return emptyMap()
        BotExchangeOrders.expire(bot)
        val bids = LinkedHashMap<Int, Bid>()
        for ((id, bid) in bids(bot.world)) {
            val price = if (bid.account == bot.username) bid.otherPrice else bid.price
            // What a shop would pay is left to [depth], as working it out for every item costs too much.
            if (price > 0 && price >= bot.world.economy.peekPrice(id) / 2L) bids[id] = Bid(price, bid.quantity)
        }
        return bids
    }

    private fun bids(world: World): Map<Int, ExchangeBid> {
        val tick = world.currentTick
        val snapshot = bidSnapshots[world]
        if (snapshot?.tick == tick) return snapshot.bids
        val bids = world.exchange?.bids().orEmpty()
        bidSnapshots[world] = BidSnapshot(tick, bids)
        return bids
    }

    /**
     * If the bot works for what others buy on the exchange: it seeks profit, or it was short of coins a while ago, and
     * it has no bank PIN, which would keep it from selling at the desks. It only reads.
     */
    fun takesPart(bot: Bot): Boolean = bot.bankPin.isEmpty() &&
        (BotMarketPreference.profitSeeking(bot) || BotExchangeOrders.shortOfCoins(bot))

    /**
     * The least that an offer has to pay for one to count: half of the guide price, and no less than what a shop or
     * alchemy would bring.
     */
    fun floor(bot: Bot, id: Int): Long =
        maxOf(bot.world.economy.peekPrice(id) / 2L, BotExchangePricing.saleFloor(bot, id), 1L)

    /**
     * The open buy offers of others that count for this bot, or `null`. Together they pay at least
     * `exchange.bot_min_offer`. A bot that already works for offers of the item keeps seeing them.
     */
    fun orders(bot: Bot, id: Int): ExchangeDepth? {
        if (!BotExchangeBook.open(bot) || bot.bankPin.isNotEmpty()) return null
        val working = BotExchangeOrders.work(bot, id) != null
        // New work needs a slot to sell in when it is done.
        if (!working && (!takesPart(bot) || !BotExchangeOrders.hasSlot(bot))) return null
        val orders = BotExchangeBook.wanted(bot, id, floor(bot, id), Int.MAX_VALUE) ?: return null
        return orders.takeIf { working || value(it.levels, Long.MAX_VALUE) >= minimumValue() }
    }

    private fun minimumValue(): Int = Luna.settings().exchange().botMinOffer()

    /** What these offers pay for [amount] items, taking the levels in their order. */
    private fun value(levels: List<ExchangeDepth.Level>, amount: Long): Long {
        var left = amount
        return levels.sumOf { level ->
            val taken = minOf(left, level.quantity.toLong()).coerceAtLeast(0L)
            left -= taken
            taken * level.price
        }
    }

    /** What the open buy offers pay for [amount] of an item, the best ones first. */
    fun deskValue(bot: Bot, id: Int, amount: Long): Long = value(orders(bot, id)?.levels.orEmpty(), amount)

    /**
     * If selling [amount] of an item at the desks is worth work for this bot: the offers pay at least
     * `exchange.bot_min_offer` for that many, or it works for them already.
     */
    fun worthDesks(bot: Bot, id: Int, amount: Long): Boolean {
        val levels = orders(bot, id)?.levels ?: return false
        return BotExchangeOrders.work(bot, id) != null || value(levels, amount) >= minimumValue()
    }

    /**
     * If [coins] spent on [units] of an item come back with the margin when the goods go for the guide price. Coins are
     * only spent for an offer of the exchange when they do, as it can be gone when the goods are there.
     */
    fun paysAtGuide(bot: Bot, id: Int, coins: Long, units: Long): Boolean = coins <= 0L ||
        ProductionSaleGuard.minimumGross(coins, units, taxed = false) <= bot.world.economy.peekPrice(id)

    /**
     * If goods of this amount can be sold: at the desks when the offers pay enough for them, and by hand when they make
     * a lot.
     */
    fun sellable(bot: Bot, id: Int, amount: Int): Boolean =
        amount > 0 && worthDesks(bot, id, amount.toLong()) || BotTradeManager.hasNativeSaleStock(bot, id, amount)

    /** What a hunt counts for one of an item: an offer of the exchange counts for no more than the guide price. */
    fun huntPrice(bot: Bot, id: Int, bid: Long): Long {
        if (orders(bot, id) == null) return bid
        val hand = depth(bot, id, desk = false).firstOrNull()?.unitPrice ?: 0L
        return maxOf(hand, minOf(bid, bot.world.economy.peekPrice(id)))
    }

    private fun candidatePrices(world: World): Map<Int, Long> {
        val tick = world.currentTick
        val snapshot = candidates[world]
        if (snapshot?.tick == tick) return snapshot.prices
        val prices = LinkedHashMap<Int, Long>()
        for (trader in traders(world)) {
            val bid = trader.nativeProfitBid() ?: continue
            val id = bid.item.id
            prices[id] = maxOf(prices[id] ?: 0L, bid.price)
        }
        candidates[world] = CandidateSnapshot(tick, prices)
        return prices
    }

    fun depth(bot: Bot, id: Int, now: Long = System.currentTimeMillis(), excluding: String? = null,
              desk: Boolean = true): List<Depth> {
        val buyers = HashMap<String, BotTradeItem>()
        val suppliers = ArrayList<BotTradeItem>()
        for (trader in traders(bot)) {
            trader.profitGatheringPurchase(id)?.let { buyers[trader.bot.username] = it }
            trader.profitGatheringSupply(id)?.let(suppliers::add)
        }
        val offers = if (desk) orders(bot, id)?.levels.orEmpty() else emptyList()
        val promised = promised(bot.world, id, now, excluding)
        val promisedDesk = deskPromised(bot.world, id, now, excluding)
        // One who has an offer at the desks and also asks by hand wants the goods once.
        var twice = if (offers.isEmpty()) 0L else buyers.entries.sumOf { (name, quote) ->
            minOf(quote.item.amount.toLong(), bot.world.exchange?.offersOf(name).orEmpty()
                .filter { it.itemId == id && it.type == OfferType.BUY && it.state == OfferState.OPEN }
                .sumOf { it.remaining.toLong() })
        }
        val hand = buyers.values.groupBy { it.price }
        val offered = offers.associate { it.price.toLong() to it.quantity }
        var units = 0L
        var exchangeUnits = 0L
        return (hand.keys + offered.keys).sortedDescending().mapNotNull { price ->
            units += hand[price]?.sumOf { it.item.amount.toLong() } ?: 0L
            exchangeUnits += offered[price] ?: 0
            val advertised = suppliers.filter { it.price <= price }.sumOf { it.item.amount.toLong() }
            val available = ((units - advertised - promised).coerceAtLeast(0L) +
                (exchangeUnits - twice - promisedDesk).coerceAtLeast(0L))
                .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            if (available > 0) Depth(available, price) else null
        }
    }

    /**
     * Starts or enlarges a commitment only when all output has current native buyers.
     * A failed increase preserves the earlier commitment.
     */
    fun reserve(bot: Bot, identity: String, quantities: Map<Int, Long>, deadline: Long,
                minimumPrices: Map<Int, Long> = emptyMap()): Boolean {
        val now = System.currentTimeMillis()
        if (!valid(bot, identity, quantities, deadline, now) || quantities.isEmpty()) return false
        if (quantities.any { (id, quantity) ->
                // Offers of the desks only count when what they pay is worth the work.
                depth(bot, id, now, identity, desk = worthDesks(bot, id, quantity)).none {
                    it.quantity >= quantity && it.unitPrice >= (minimumPrices[id] ?: 1L) &&
                        it.unitPrice >= (BotTradeManager.MINIMUM_OFFER_VALUE + quantity - 1L) / quantity
                }
            }) return false
        hold(bot, identity, quantities, deadline, quantities.mapValues { minimumPrices[it.key] ?: 1L })
        return true
    }

    /** Starts the work for the offers of each item in [least] before the lease, so that the lease holds them. */
    private fun hold(bot: Bot, identity: String, quantities: Map<Int, Long>, deadline: Long, least: Map<Int, Long>) {
        least.forEach { (id, price) -> mark(bot, identity, id, quantities.getValue(id), deadline, price) }
        replace(bot, identity, quantities, deadline)
    }

    /**
     * Starts the work of a bot for open buy offers, for what of [quantity] nobody else has taken on. It is nothing if no
     * offer of at least [least] counts for the bot, or if new work would sell them less than `exchange.bot_min_offer`
     * is worth.
     */
    fun mark(bot: Bot, identity: String, id: Int, quantity: Long, deadline: Long, least: Long = 1L) {
        val levels = orders(bot, id)?.levels?.filter { it.price >= least } ?: return
        val free = levels.sumOf { it.quantity.toLong() } -
            deskPromised(bot.world, id, System.currentTimeMillis(), identity)
        val amount = minOf(quantity, free).toInt()
        if (amount < 1 ||
            BotExchangeOrders.work(bot, id) == null && value(levels, amount.toLong()) < minimumValue()) return
        var left = amount
        val price = levels.first { level -> left -= level.quantity; left <= 0 }.price
        BotExchangeOrders.begin(bot, Order(id, amount, price), deadline + BotExchangeOrders.SALE_MILLIS)
    }

    /**
     * Tracks already committed work or owned cargo through a later sale. An empty basket releases the lease.
     *
     * @param least The items whose open buy offers the work is for, and the least it takes for one of each.
     */
    fun track(bot: Bot, identity: String, quantities: Map<Int, Long>, deadline: Long,
              least: Map<Int, Long> = emptyMap()): Boolean {
        if (quantities.isEmpty()) {
            val previous = leases[identity] ?: return true
            if (previous.world !== bot.world || previous.owner != bot.username) return false
            release(identity)
            return true
        }
        if (!valid(bot, identity, quantities, deadline, System.currentTimeMillis())) return false
        hold(bot, identity, quantities, deadline, least)
        return true
    }

    /** What is promised to those who trade by hand. */
    fun promised(world: World, id: Int, now: Long, excluding: String? = null): Long {
        expire(now)
        val own = excluding?.let(leases::get)?.takeIf { it.world === world && it.deadline > now }
        val mine = own?.let { (it.quantities[id] ?: 0L) - (it.desk[id] ?: 0L) } ?: 0L
        return ((pressure[world]?.get(id) ?: 0L) - mine).coerceAtLeast(0L)
    }

    /** What is promised to offers of the exchange. */
    fun deskPromised(world: World, id: Int, now: Long, excluding: String? = null): Long {
        expire(now)
        val own = excluding?.let(leases::get)?.takeIf { it.world === world && it.deadline > now }
        return ((deskPressure[world]?.get(id) ?: 0L) - (own?.desk?.get(id) ?: 0L)).coerceAtLeast(0L)
    }

    fun release(identity: String) {
        val previous = leases.remove(identity) ?: return
        deadlines.remove(previous)
        adjust(previous, -1)
    }

    fun expire(now: Long = System.currentTimeMillis()) {
        repeat(EXPIRATIONS_PER_CHECK) {
            val earliest = deadlines.firstOrNull() ?: return
            if (earliest.deadline > now) return
            release(earliest.identity)
        }
    }

    private fun valid(bot: Bot, identity: String, quantities: Map<Int, Long>, deadline: Long, now: Long): Boolean {
        expire(now)
        val previous = leases[identity]
        val capacity = if (previous == null) leases.size < MAX_LEASES else
            previous.world === bot.world && previous.owner == bot.username
        return capacity && identity.isNotBlank() && deadline > now && quantities.size <= MAX_OUTPUTS &&
            quantities.all { (id, quantity) -> id >= 0 && quantity in 1..Int.MAX_VALUE.toLong() }
    }

    private fun replace(bot: Bot, identity: String, quantities: Map<Int, Long>, deadline: Long) {
        release(identity)
        val now = System.currentTimeMillis()
        // Goods of a bot that works for offers go to the desks first, so they are promised there first.
        val desk = quantities.mapNotNull { (id, quantity) ->
            if (BotExchangeOrders.work(bot, id) == null) return@mapNotNull null
            val free = (orders(bot, id)?.quantity?.toLong() ?: 0L) - deskPromised(bot.world, id, now)
            (id to minOf(quantity, free)).takeIf { it.second > 0L }
        }.toMap()
        // The sale comes after the work.
        val until = if (desk.isEmpty()) deadline else deadline + BotExchangeOrders.SALE_MILLIS
        val lease = Lease(bot.world, bot.username, identity, quantities.toMap(), until, desk)
        leases[identity] = lease
        deadlines.add(lease)
        adjust(lease, 1)
    }

    private fun adjust(lease: Lease, direction: Int) {
        fun apply(totals: HashMap<World, MutableMap<Int, Long>>, quantities: Map<Int, Long>) {
            val byItem = totals.getOrPut(lease.world) { HashMap() }
            for ((id, quantity) in quantities) {
                val amount = (byItem[id] ?: 0L) + direction * quantity
                if (amount > 0) byItem[id] = amount else byItem.remove(id)
            }
            if (byItem.isEmpty()) totals.remove(lease.world)
        }
        apply(pressure, lease.quantities.mapValues { (id, quantity) -> quantity - (lease.desk[id] ?: 0L) })
        apply(deskPressure, lease.desk)
    }
}
