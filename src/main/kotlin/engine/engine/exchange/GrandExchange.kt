package engine.exchange

import io.luna.game.model.def.ItemExchangeDefinition
import org.apache.logging.log4j.LogManager
import java.math.BigDecimal
import java.util.PriorityQueue
import java.util.concurrent.TimeUnit
import java.util.function.IntFunction
import java.util.function.IntPredicate
import java.util.function.LongSupplier

/**
 * The offers of the Grand Exchange and the rules by which they trade.
 *
 * A buy offer and a sell offer for one item trade when the buy price is at or above the sell price and they belong to
 * different accounts. An offer takes the best price first, then the oldest offer. The price is that of the older of the
 * two, so the newer one gets the better deal, and a buyer gets back what they offered above it. Offers of an account that
 * has been logged out for too long wait, keeping their place, until it logs in.
 *
 * An account can buy only so many of an item in 4 hours, counted from the first one that it bought. Items with the same
 * [ItemExchangeDefinition.group] share that count. A buy offer that has used up the limit waits in its place until the
 * limit is back, see [renewBuyLimits]. Selling is not limited. While the sales tax is on, it comes out of what a seller
 * is given, see [saleTax].
 *
 * This class moves no items or coins. Whoever places an offer takes what it holds from the owner first, and whoever
 * [collect]s from it gives that to the owner. It also does not check [ExchangeSettings.enabled].
 *
 * All of its state belongs to the game thread. It is not safe to call from any other thread.
 *
 * @param slots How many offers one account can have at once.
 * @param offlinePauseDays After how many days logged out an account is paused.
 * @param clock The time in milliseconds.
 * @param isListed If an unnoted item id may be offered. By default the list of [ItemExchangeDefinition] decides.
 * @param definition The buy limit, group and tax exemption of an unnoted item id. An item without a definition has no
 * limit and is taxed. By default the list of [ItemExchangeDefinition] decides.
 * @param taxPercent The sales tax in percent, from 0 to 99, or `null` while the tax is off.
 * @param buyLimitMultiplier What every buy limit is multiplied by.
 * @author cbartram
 */
class GrandExchange(
    private val slots: Int,
    offlinePauseDays: Int,
    private val clock: LongSupplier,
    private val isListed: IntPredicate = IntPredicate { id ->
        ItemExchangeDefinition.find(id).map { it.id() == id }.orElse(false)
    },
    private val definition: IntFunction<ItemExchangeDefinition?> = IntFunction { id ->
        ItemExchangeDefinition.ALL.get(id).orElse(null)
    },
    taxPercent: Int? = null,
    private val buyLimitMultiplier: Double = 1.0
) {

    constructor(settings: ExchangeSettings, clock: LongSupplier) : this(
        settings.slots(),
        settings.offlinePauseDays(),
        clock,
        taxPercent = if (settings.taxEnabled()) settings.taxPercent() else null,
        buyLimitMultiplier = settings.buyLimitMultiplier())

    /**
     * Why an offer was not placed.
     */
    enum class Refusal {
        /** The quantity is below 1. */
        QUANTITY,

        /** The price is below 1. */
        PRICE,

        /** Quantity times price is more than the largest stack of coins. */
        TOO_EXPENSIVE,

        /** The item is not on the exchange, or is a bank note. */
        NOT_LISTED,

        /** Every slot of the account is in use. */
        NO_FREE_SLOT,

        /** The slot that was asked for is in use or does not exist. */
        SLOT_UNAVAILABLE
    }

    /**
     * What became of a call to [place].
     */
    sealed interface PlaceResult {

        /** The offer was placed. [offer] is as it is after the trades that it caused at once. */
        data class Placed(val offer: ExchangeOffer) : PlaceResult

        /** Nothing changed. */
        data class Refused(val reason: Refusal) : PlaceResult
    }

    private val pauseAfter = TimeUnit.DAYS.toMillis(offlinePauseDays.toLong())

    private val entries = LinkedHashMap<Long, BookEntry>()

    private val accounts = HashMap<String, ExchangeAccount>()

    private val books = HashMap<Int, OrderBook>()

    /** The settings give it at the start, and only a test changes it afterwards. */
    internal var taxPercent = taxPercent

    /** Every running buy limit window, the one that ends first at the head. */
    private val windows = PriorityQueue<BuyWindow>(compareBy { it.start })

    private val listeners = ArrayList<ExchangeListener>()

    private val pending = ArrayDeque<ExchangeEvent>()

    private var publishing = false

    private var nextId = 1L

    init {
        require(slots > 0) { "exchange.slots must be at least 1." }
        require(offlinePauseDays > 0) { "exchange.offline_pause_days must be at least 1." }
        // At 100 a finished sale would leave nothing to collect, and collecting is what frees the slot.
        require(taxPercent == null || taxPercent in 0..99) { "exchange.tax_percent must be from 0 to 99." }
        require(buyLimitMultiplier > 0 && buyLimitMultiplier.isFinite()) {
            "exchange.buy_limit_multiplier must be above 0."
        }
    }

    /**
     * Adds a listener for everything that happens from now on.
     */
    fun addListener(listener: ExchangeListener) {
        listeners += listener
    }

    /**
     * Places an offer and trades as much of it as can trade now. A buy offer holds [quantity] times [price] in coins,
     * and a sell offer holds [quantity] items. Offers whose buy limit is back trade first, so their events come before
     * [ExchangeEvent.Placed].
     *
     * @param account The canonical username of the owner.
     * @param itemId The unnoted id of the item.
     * @param slot The slot to use, or `null` for the first free one.
     */
    fun place(account: String, type: OfferType, itemId: Int, quantity: Int, price: Int,
              slot: Int? = null): PlaceResult {
        if (quantity < 1) return PlaceResult.Refused(Refusal.QUANTITY)
        if (price < 1) return PlaceResult.Refused(Refusal.PRICE)
        if (quantity > Int.MAX_VALUE / price) return PlaceResult.Refused(Refusal.TOO_EXPENSIVE)
        if (!isListed.test(itemId)) return PlaceResult.Refused(Refusal.NOT_LISTED)

        val used = accounts[account]?.slots
        val free = if (slot != null) {
            slot.takeIf { it in 0 until slots && used?.containsKey(it) != true }
                ?: return PlaceResult.Refused(Refusal.SLOT_UNAVAILABLE)
        } else {
            (0 until slots).firstOrNull { used?.containsKey(it) != true }
                ?: return PlaceResult.Refused(Refusal.NO_FREE_SLOT)
        }

        val now = clock.asLong
        // Offers that waited for a limit which is back trade before the new one arrives.
        renew(now)
        val offer = ExchangeOffer(nextId++, account, type, itemId, quantity, price, free, now)
        val item = definition.apply(itemId)
        val group = item?.group()?.orElse(null)
        val owner = account(account)
        val counted = owner.limits.getOrPut(group ?: itemId) { BuyLimit() }
        val entry = BookEntry(offer, owner, group, item?.let { scaledLimit(it) }, counted)
        entries[offer.id] = entry
        entry.owner.slots[free] = entry
        book(itemId).side(type).add(entry)
        pending += ExchangeEvent.Placed(offer)
        match(entry, now)
        val result = PlaceResult.Placed(entry.offer)
        publish()
        return result
    }

    /**
     * Ends an open offer. What it still holds becomes ready to collect, and it keeps its slot until that and anything
     * that it traded before has been collected.
     *
     * @param account The owner of the offer.
     * @return `false` if the account has no open offer with this id.
     */
    fun abort(account: String, offerId: Long): Boolean {
        val entry = ownedBy(account, offerId) ?: return false
        val offer = entry.offer
        if (offer.state != OfferState.OPEN) return false

        books.getValue(offer.itemId).side(offer.type).remove(entry)
        entry.offer = offer.copy(
            state = OfferState.ABORTED,
            readyItems = offer.readyItems + offer.heldItems,
            readyCoins = offer.readyCoins + offer.heldCoins)
        pending += ExchangeEvent.Aborted(entry.offer, clock.asLong)
        publish()
        return true
    }

    /**
     * Takes items and coins out of what is ready to collect. An offer that has ended and has nothing left is removed,
     * which frees its slot.
     *
     * @param account The owner of the offer.
     * @return `false`, with nothing changed, if the account has no such offer, both amounts are zero, or either amount
     * is negative or more than is ready.
     */
    fun collect(account: String, offerId: Long, items: Int, coins: Long): Boolean {
        val entry = ownedBy(account, offerId) ?: return false
        val offer = entry.offer
        if (items !in 0..offer.readyItems || coins !in 0..offer.readyCoins || (items == 0 && coins == 0L)) {
            return false
        }

        entry.offer = offer.copy(readyItems = offer.readyItems - items, readyCoins = offer.readyCoins - coins)
        if (entry.offer.isDone) {
            entries.remove(offerId)
            entry.owner.slots.remove(offer.slot)
        }
        pending += ExchangeEvent.Collected(entry.offer, items, coins)
        publish()
        return true
    }

    /**
     * Records that an account logged out at [at]. Its offers keep trading until it has been away for long enough to be
     * paused. An account that is already logged out keeps the earlier time, so only [loggedIn] ends a pause.
     */
    fun loggedOut(account: String, at: Long) {
        val owner = account(account)
        if (owner.awaySince != null) return
        owner.awaySince = at
        pending += ExchangeEvent.Away(account, at)
        publish()
    }

    /**
     * Records that an account is logged in, and trades what its offers can trade now. Buy limits that are due are given
     * back before that, while the account still waits, so that its offers then meet the best of all that can trade.
     */
    fun loggedIn(account: String) {
        val owner = accounts[account] ?: return
        val now = clock.asLong
        renew(now)
        if (owner.awaySince != null) {
            owner.awaySince = null
            pending += ExchangeEvent.Away(account, null)
        }
        matchOpen(owner, null, now)
        publish()
    }

    /**
     * Matches the open offers of an account again, for when something that kept them waiting has ended. The offers of one
     * item go in the order of the book, and each trade takes the price of the older offer.
     *
     * @param itemId The only item to match, or `null` for all of them.
     */
    fun rematch(account: String, itemId: Int? = null) {
        val owner = accounts[account] ?: return
        val now = clock.asLong
        renew(now)
        matchOpen(owner, itemId, now)
        publish()
    }

    /**
     * Gives back the buy limits whose 4 hours are over and trades the offers that were waiting for them. It is cheap
     * enough to call on every tick: while no limit is due, it looks at one value and returns. [place], [loggedIn] and
     * [rematch] do the same before they match.
     *
     * Offers whose limits are back at the same call trade by price and then age. A limit that began before the clock
     * was set back stays in use until the clock is 4 hours past its beginning.
     */
    fun renewBuyLimits() {
        renew(clock.asLong)
        publish()
    }

    /**
     * How many of an item one account can buy in 4 hours, or `null` if the item has no limit.
     */
    fun buyLimit(itemId: Int): Int? = definition.apply(itemId)?.let { scaledLimit(it) }

    /**
     * How many of an item an account can still buy now, or `null` if the item has no limit.
     */
    fun leftToBuy(account: String, itemId: Int): Int? {
        val item = definition.apply(itemId) ?: return null
        val owner = accounts[account] ?: return scaledLimit(item)
        val window = owner.limits[item.group().orElse(null) ?: itemId]?.window
        return leftOfLimit(window, scaledLimit(item), clock.asLong)
    }

    /**
     * The sales tax that a sale would cost the seller now: a percentage of [price], rounded down and at most 5,000,000,
     * for each of the [quantity] items. It is 0 for an exempt item and for a price too low to be taxed.
     *
     * @return The coins of tax, or `null` while the tax is off.
     */
    fun saleTax(itemId: Int, price: Int, quantity: Int): Long? {
        val percent = taxPercent ?: return null
        if (definition.apply(itemId)?.taxFree() == true) return 0L
        return minOf(price.toLong() * percent / 100, MAX_TAX_PER_ITEM) * quantity
    }

    /**
     * If the offers of an account are waiting because it has been logged out for too long.
     */
    fun isPaused(account: String): Boolean = accounts[account]?.let { isPaused(it, clock.asLong) } ?: false

    /**
     * The offer with this id, if it is still on the exchange.
     */
    fun offer(offerId: Long): ExchangeOffer? = entries[offerId]?.offer

    /**
     * Every offer of an account that is using a slot, by slot.
     */
    fun offersOf(account: String): List<ExchangeOffer> =
        accounts[account]?.slots?.values?.map { it.offer } ?: emptyList()

    /**
     * Every offer on the exchange, open or waiting to be collected, the oldest first.
     */
    fun offers(): List<ExchangeOffer> = entries.values.map { it.offer }

    /**
     * The open offers of one side of an item in the order in which they trade, including paused ones.
     */
    fun book(itemId: Int, type: OfferType): List<ExchangeOffer> =
        books[itemId]?.side(type)?.map { it.offer } ?: emptyList()

    private fun ownedBy(account: String, offerId: Long) = entries[offerId]?.takeIf { it.offer.account == account }

    private fun account(name: String) = accounts.getOrPut(name) { ExchangeAccount() }

    private fun book(itemId: Int) = books.getOrPut(itemId) { OrderBook() }

    private fun isPaused(owner: ExchangeAccount, now: Long): Boolean {
        val since = owner.awaySince ?: return false
        return now - since >= pauseAfter
    }

    /**
     * How many of an open offer may trade now. An offer for which this is zero is passed over and keeps its place.
     */
    private fun tradeable(entry: BookEntry, now: Long): Int {
        if (isPaused(entry.owner, now)) return 0
        val limit = entry.limit
        if (limit == null || entry.offer.type == OfferType.SELL) return entry.offer.remaining
        return minOf(entry.offer.remaining, leftOfLimit(entry.counted.window, limit, now))
    }

    private fun scaledLimit(item: ItemExchangeDefinition): Int =
        BigDecimal.valueOf(buyLimitMultiplier)
            .multiply(BigDecimal.valueOf(item.limit().toLong()))
            .min(BigDecimal.valueOf(Int.MAX_VALUE.toLong()))
            .toInt()
            .coerceAtLeast(1)

    private fun isOver(window: BuyWindow, now: Long) = now - window.start >= LIMIT_WINDOW

    private fun leftOfLimit(window: BuyWindow?, limit: Int, now: Long): Int {
        if (window == null || isOver(window, now)) return limit
        return if (window.bought >= limit) 0 else (limit - window.bought).toInt()
    }

    /**
     * Counts a purchase against the buy limit, which begins the 4 hours if they are not running.
     */
    private fun countBought(buy: BookEntry, quantity: Int, now: Long) {
        if (buy.limit == null) return
        var window = buy.counted.window
        if (window == null || isOver(window, now)) {
            window = BuyWindow(buy.counted, buy.offer.account, buy.offer.itemId, buy.group, now)
            buy.counted.window = window
            windows.add(window)
            pending += ExchangeEvent.LimitStarted(window.account, window.itemId, window.group, now)
        }
        window.bought += quantity
    }

    /**
     * [renewBuyLimits] without delivering the events.
     */
    private fun renew(now: Long) {
        val freed = ArrayList<BookEntry>()
        while (true) {
            val window = windows.peek()?.takeIf { isOver(it, now) } ?: break
            windows.remove()
            // A window that a later one has replaced holds nothing back.
            if (window.counted.window !== window) continue
            window.counted.window = null
            pending += ExchangeEvent.LimitEnded(window.account, window.itemId, window.group)
            accounts.getValue(window.account).slots.values.filterTo(freed) {
                it.offer.state == OfferState.OPEN && it.offer.type == OfferType.BUY && it.counted === window.counted
            }
        }
        freed.sortWith(compareByDescending<BookEntry> { it.offer.price }.thenBy { it.offer.id })
        for (entry in freed) {
            match(entry, now)
        }
    }

    /**
     * Matches the open offers of one account, of one item or of all, without delivering the events.
     */
    private fun matchOpen(owner: ExchangeAccount, itemId: Int?, now: Long) {
        val open = owner.slots.values.filter {
            it.offer.state == OfferState.OPEN && (itemId == null || it.offer.itemId == itemId)
        }
        // Buys and sells of one account never meet, so only the order within one side matters.
        val ordered = open.sortedWith(
            compareBy<BookEntry> { if (it.offer.type == OfferType.BUY) -it.offer.price else it.offer.price }
                .thenBy { it.offer.id })
        for (entry in ordered) {
            match(entry, now)
        }
    }

    /**
     * Trades one open offer against the other side of its book.
     */
    private fun match(entry: BookEntry, now: Long) {
        if (tradeable(entry, now) == 0) return
        val type = entry.offer.type
        val book = books.getValue(entry.offer.itemId)
        val others = book.side(if (type == OfferType.BUY) OfferType.SELL else OfferType.BUY).iterator()
        while (others.hasNext()) {
            val available = tradeable(entry, now)
            if (available == 0) break
            val other = others.next()
            val buy = if (type == OfferType.BUY) entry else other
            val sell = if (type == OfferType.BUY) other else entry
            if (buy.offer.price < sell.offer.price) break
            if (other.owner === entry.owner) continue
            val quantity = minOf(available, tradeable(other, now))
            if (quantity == 0) continue

            val price = if (entry.offer.id < other.offer.id) entry.offer.price else other.offer.price
            settle(buy, sell, quantity, price, now)
            if (other.offer.state != OfferState.OPEN) {
                others.remove()
            }
        }
        if (entry.offer.state != OfferState.OPEN) {
            book.side(type).remove(entry)
        }
    }

    /**
     * Applies one trade to both offers.
     */
    private fun settle(buy: BookEntry, sell: BookEntry, quantity: Int, price: Int, now: Long) {
        val coins = quantity.toLong() * price
        val bought = buy.offer
        val sold = sell.offer
        val refund = quantity.toLong() * bought.price - coins
        val tax = saleTax(sold.itemId, price, quantity) ?: 0L
        countBought(buy, quantity, now)
        buy.offer = bought.copy(
            filled = bought.filled + quantity,
            coins = bought.coins + coins,
            readyItems = bought.readyItems + quantity,
            readyCoins = bought.readyCoins + refund,
            state = stateAfter(bought, quantity))
        sell.offer = sold.copy(
            filled = sold.filled + quantity,
            coins = sold.coins + coins - tax,
            readyCoins = sold.readyCoins + coins - tax,
            tax = sold.tax + tax,
            state = stateAfter(sold, quantity))
        pending += ExchangeEvent.Traded(ExchangeTrade(bought.itemId, quantity, price, tax, buy.offer, sell.offer, now))
    }

    private fun stateAfter(offer: ExchangeOffer, quantity: Int) =
        if (quantity == offer.remaining) OfferState.FINISHED else OfferState.OPEN

    /**
     * Delivers the waiting events. A call that is made by a listener leaves its events to the delivery that is already
     * running, which keeps them in order.
     */
    private fun publish() {
        if (publishing) return
        publishing = true
        try {
            while (true) {
                val event = pending.removeFirstOrNull() ?: break
                for (listener in listeners.toList()) {
                    try {
                        listener.onEvent(event)
                    } catch (e: Throwable) {
                        // The exchange has already changed, so nothing may reach the caller or stop the delivery.
                        logger.error("A Grand Exchange listener failed on {}.", event, e)
                    }
                }
            }
        } finally {
            publishing = false
        }
    }

    private companion object {
        private val logger = LogManager.getLogger()

        private const val MAX_TAX_PER_ITEM = 5_000_000L

        private val LIMIT_WINDOW = TimeUnit.HOURS.toMillis(4)
    }
}
