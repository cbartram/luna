package engine.exchange

/**
 * One trade between a buy offer and a sell offer of the same item. Both offers are as they were right after it.
 *
 * @param itemId The unnoted id of the item.
 * @param quantity How many changed hands.
 * @param price What was paid for each, before tax.
 * @param tax The sales tax that the seller paid for all of them. 0 while the tax is off.
 * @param time When they traded, in milliseconds.
 * @author cbartram
 */
data class ExchangeTrade(
    val itemId: Int,
    val quantity: Int,
    val price: Int,
    val tax: Long,
    val buy: ExchangeOffer,
    val sell: ExchangeOffer,
    val time: Long
) {

    /**
     * The offer that was there first, which set the [price].
     */
    val first: ExchangeOffer
        get() = if (buy.id < sell.id) buy else sell

    /**
     * What the buyer paid in total.
     */
    val coins: Long
        get() = quantity.toLong() * price
}

/**
 * How much an account has bought against one running buy limit, which is that of [group], or of [itemId] if there is no
 * group. The 4 hours began at [since].
 *
 * @author cbartram
 */
data class BuyCount(val account: String, val itemId: Int, val group: String?, val since: Long, val bought: Long)

/**
 * A change on the Grand Exchange. The events hold the results of everything that happened to the offers, so they can be
 * applied in order to rebuild the offers without matching them again. The buy limits follow from
 * [LimitStarted], [LimitEnded] and the quantity of each [Traded] for its buyer.
 *
 * @author cbartram
 */
sealed interface ExchangeEvent {

    /** An offer was placed. Nothing of it has traded yet, trades that it causes follow. */
    data class Placed(val offer: ExchangeOffer) : ExchangeEvent

    /**
     * Two offers traded. [count] is the buyer's buy limit right after it, or `null` if the item has none.
     */
    data class Traded(val trade: ExchangeTrade, val count: BuyCount? = null) : ExchangeEvent

    /** An offer was ended by its owner at [time], and what it still held is ready to collect. */
    data class Aborted(val offer: ExchangeOffer, val time: Long) : ExchangeEvent

    /** [items] and [coins] were collected from an offer. The offer is gone if it [ExchangeOffer.isDone]. */
    data class Collected(val offer: ExchangeOffer, val items: Int, val coins: Long) : ExchangeEvent

    /**
     * The 4 hours of a buy limit began at [since], with nothing bought yet. It replaces any earlier count of the same
     * limit, which is that of [group], or of [itemId] if there is no group. It comes before the [Traded] that counts
     * first against it.
     */
    data class LimitStarted(val account: String, val itemId: Int, val group: String?, val since: Long) : ExchangeEvent

    /** A buy limit that began with these values is back in full, and its count is gone. */
    data class LimitEnded(val account: String, val itemId: Int, val group: String?) : ExchangeEvent

    /** An account logged out at [since], or logged in if that is `null`. */
    data class Away(val account: String, val since: Long?) : ExchangeEvent
}

/**
 * Hears every [ExchangeEvent], in the order in which they happened.
 *
 * A listener is called on the game thread, after the operation that caused the event has finished all its matching. The
 * exchange may therefore already be further along than the event, so read the values in the event. A listener may call
 * the exchange. The events of that call are delivered after the ones that are already waiting, once the listener has
 * returned. Whatever a listener throws is logged, reaches no caller and keeps no event from any listener.
 *
 * @author cbartram
 */
fun interface ExchangeListener {
    fun onEvent(event: ExchangeEvent)
}
