package engine.exchange

import io.luna.game.model.def.ItemExchangeDefinition
import java.util.concurrent.TimeUnit

/**
 * One trade of the [SimpleExchange].
 *
 * @author cbartram
 */
internal data class SimpleTrade(val buy: Long, val sell: Long, val quantity: Int, val price: Int, val tax: Long)

/**
 * One offer of the [SimpleExchange].
 *
 * @author cbartram
 */
internal data class SimpleOffer(
    val id: Long,
    val account: String,
    val type: OfferType,
    val item: Int,
    val quantity: Int,
    val price: Int,
    var filled: Int = 0,
    var coins: Long = 0,
    var readyItems: Int = 0,
    var readyCoins: Long = 0,
    var state: OfferState = OfferState.OPEN,
    var tax: Long = 0
)

/**
 * One buy limit of the [SimpleExchange].
 *
 * @author cbartram
 */
internal data class SimpleWindow(val start: Long, var bought: Int)

/**
 * A second implementation of the matching rules, the buy limits and the tax to compare [GrandExchange] with. It keeps
 * no book: it looks through every offer for each single trade.
 *
 * @author cbartram
 */
internal class SimpleExchange(
    private val pauseDays: Int,
    private val items: (Int) -> ItemExchangeDefinition?,
    private val taxPercent: Int?
) {

    val offers = LinkedHashMap<Long, SimpleOffer>()

    val away = HashMap<String, Long>()

    val trades = mutableListOf<SimpleTrade>()

    /** The buy limits by account and by group or item id. */
    val windows = HashMap<Pair<String, Any>, SimpleWindow>()

    private var nextId = 1L

    private val known = HashSet<String>()

    fun place(account: String, type: OfferType, item: Int, quantity: Int, price: Int, slots: Int,
              now: Long): Boolean {
        if (offers.values.count { it.account == account } >= slots) return false
        renew(now)
        val offer = SimpleOffer(nextId++, account, type, item, quantity, price)
        offers[offer.id] = offer
        known += account
        match(offer, now)
        return true
    }

    fun abort(id: Long): Boolean {
        val offer = offers[id]?.takeIf { it.state == OfferState.OPEN } ?: return false
        offer.state = OfferState.ABORTED
        val left = offer.quantity - offer.filled
        if (offer.type == OfferType.BUY) {
            offer.readyCoins += left.toLong() * offer.price
        } else {
            offer.readyItems += left
        }
        return true
    }

    fun collect(id: Long, items: Int, coins: Long) {
        val offer = offers.getValue(id)
        offer.readyItems -= items
        offer.readyCoins -= coins
        if (offer.state != OfferState.OPEN && offer.readyItems == 0 && offer.readyCoins == 0L) {
            offers.remove(id)
        }
    }

    fun renew(now: Long) {
        val over = windows.filterValues { now - it.start >= WINDOW }.keys.toSet()
        over.forEach { windows.remove(it) }
        offers.values.filter {
            it.state == OfferState.OPEN && it.type == OfferType.BUY && (it.account to key(it.item)) in over
        }
            .sortedWith(compareByDescending<SimpleOffer> { it.price }.thenBy { it.id })
            .forEach { match(it, now) }
    }

    /** If the buy limit keeps an offer waiting, also when its 4 hours are over and nothing has renewed it yet. */
    fun isUsedUp(account: String, item: Int): Boolean {
        val limit = items(item)?.limit() ?: return false
        val window = windows[account to key(item)] ?: return false
        return window.bought >= limit
    }

    private fun key(item: Int): Any = items(item)?.group()?.orElse(null) ?: item

    /** How many of an offer may trade now, without regard to the pause. */
    private fun available(offer: SimpleOffer): Int {
        val rest = offer.quantity - offer.filled
        val limit = items(offer.item)?.limit()
        if (offer.type == OfferType.SELL || limit == null) return rest
        return minOf(rest, limit - (windows[offer.account to key(offer.item)]?.bought ?: 0))
    }

    fun loggedOut(account: String, at: Long) {
        known += account
        away.putIfAbsent(account, at)
    }

    fun loggedIn(account: String, now: Long) {
        // The exchange renews limits only for an account that it knows, while that one is still paused.
        if (account in known) renew(now)
        away.remove(account)
        offers.values.filter { it.account == account }
            .sortedWith(compareBy<SimpleOffer> { priority(it) }.thenBy { it.id })
            .forEach { match(it, now) }
    }

    private fun priority(offer: SimpleOffer) = if (offer.type == OfferType.BUY) -offer.price else offer.price

    private fun isPaused(account: String, now: Long): Boolean {
        val since = away[account] ?: return false
        return now - since >= TimeUnit.DAYS.toMillis(pauseDays.toLong())
    }

    private fun match(offer: SimpleOffer, now: Long) {
        while (offer.state == OfferState.OPEN && !isPaused(offer.account, now) && available(offer) > 0) {
            val other = offers.values
                .filter {
                    it.state == OfferState.OPEN && it.item == offer.item && it.type != offer.type &&
                            it.account != offer.account && !isPaused(it.account, now) && available(it) > 0 &&
                            if (offer.type == OfferType.BUY) it.price <= offer.price else it.price >= offer.price
                }
                .minWithOrNull(compareBy<SimpleOffer> { priority(it) }.thenBy { it.id }) ?: break
            val buy = if (offer.type == OfferType.BUY) offer else other
            val sell = if (offer.type == OfferType.BUY) other else offer
            val quantity = minOf(available(buy), available(sell))
            val price = if (offer.id < other.id) offer.price else other.price
            var tax = 0L
            if (taxPercent != null && items(sell.item)?.taxFree() != true) {
                repeat(quantity) { tax += minOf(price.toLong() * taxPercent / 100, 5_000_000) }
            }
            if (items(buy.item) != null) {
                windows.getOrPut(buy.account to key(buy.item)) { SimpleWindow(now, 0) }.bought += quantity
            }
            for (side in listOf(buy, sell)) {
                side.filled += quantity
                side.coins += quantity.toLong() * price
                if (side.filled == side.quantity) side.state = OfferState.FINISHED
            }
            buy.readyItems += quantity
            buy.readyCoins += quantity.toLong() * (buy.price - price)
            sell.coins -= tax
            sell.tax += tax
            sell.readyCoins += quantity.toLong() * price - tax
            trades += SimpleTrade(buy.id, sell.id, quantity, price, tax)
        }
    }

    private companion object {
        val WINDOW = TimeUnit.HOURS.toMillis(4)
    }
}
