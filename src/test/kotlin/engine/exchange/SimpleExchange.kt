package engine.exchange

import java.util.concurrent.TimeUnit

/**
 * One trade of the [SimpleExchange].
 *
 * @author cbartram
 */
internal data class SimpleTrade(val buy: Long, val sell: Long, val quantity: Int, val price: Int)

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
    var state: OfferState = OfferState.OPEN
)

/**
 * A second implementation of the matching rules to compare [GrandExchange] with. It keeps no book: it looks through every
 * offer for each single trade.
 *
 * @author cbartram
 */
internal class SimpleExchange(private val pauseDays: Int) {

    val offers = LinkedHashMap<Long, SimpleOffer>()

    val away = HashMap<String, Long>()

    val trades = mutableListOf<SimpleTrade>()

    private var nextId = 1L

    fun place(account: String, type: OfferType, item: Int, quantity: Int, price: Int, slots: Int,
              now: Long): Boolean {
        if (offers.values.count { it.account == account } >= slots) return false
        val offer = SimpleOffer(nextId++, account, type, item, quantity, price)
        offers[offer.id] = offer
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

    fun loggedIn(account: String, now: Long) {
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
        while (offer.state == OfferState.OPEN && !isPaused(offer.account, now)) {
            val other = offers.values
                .filter {
                    it.state == OfferState.OPEN && it.item == offer.item && it.type != offer.type &&
                            it.account != offer.account && !isPaused(it.account, now) &&
                            if (offer.type == OfferType.BUY) it.price <= offer.price else it.price >= offer.price
                }
                .minWithOrNull(compareBy<SimpleOffer> { priority(it) }.thenBy { it.id }) ?: break
            val buy = if (offer.type == OfferType.BUY) offer else other
            val sell = if (offer.type == OfferType.BUY) other else offer
            val quantity = minOf(buy.quantity - buy.filled, sell.quantity - sell.filled)
            val price = if (offer.id < other.id) offer.price else other.price
            for (side in listOf(buy, sell)) {
                side.filled += quantity
                side.coins += quantity.toLong() * price
                if (side.filled == side.quantity) side.state = OfferState.FINISHED
            }
            buy.readyItems += quantity
            buy.readyCoins += quantity.toLong() * (buy.price - price)
            sell.readyCoins += quantity.toLong() * price
            trades += SimpleTrade(buy.id, sell.id, quantity, price)
        }
    }
}
