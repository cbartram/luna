package engine.exchange

import java.util.TreeMap
import java.util.TreeSet

/**
 * The offers of one account, its running buy limits, since when it has been logged out and its last finished offers.
 *
 * @author cbartram
 */
internal class ExchangeAccount {

    var awaySince: Long? = null

    /** Set for an account that seems not to exist. Its offers do not trade. It is not saved. */
    var parked = false

    val slots = TreeMap<Int, BookEntry>()

    /** By the group name of an item, or by its id if it has no group. */
    val limits = HashMap<Any, BuyLimit>()

    /** The oldest first. */
    val history = ArrayDeque<FinishedOffer>()

    fun addHistory(finished: FinishedOffer) {
        history.addLast(finished)
        if (history.size > HISTORY_SIZE) history.removeFirst()
    }

    private companion object {
        const val HISTORY_SIZE = 40
    }
}

/**
 * What one account has bought against one buy limit. Every offer that counts against the limit holds the same instance,
 * so that matching can pass over waiting offers without looking anything up.
 *
 * @author cbartram
 */
internal class BuyLimit {

    /** The running 4 hours, or `null` while nothing is counted. */
    var window: BuyWindow? = null
}

/**
 * The 4 hours of one buy limit of one account, from [start], and how much of the limit it has [bought].
 *
 * @author cbartram
 */
internal class BuyWindow(
    val counted: BuyLimit,
    val account: String,
    val itemId: Int,
    val group: String?,
    val start: Long
) {

    var bought = 0L
}

/**
 * The place of one offer in the exchange. The value of [offer] is replaced on every change, while its id and price, which
 * order the book, stay the same.
 *
 * @param group The group whose buy limit the item shares, or `null` if it has no group.
 * @param counted What the owner has bought against the offer's buy limit.
 * @param limit The buy limit of the item, or `null` if it has none.
 *
 * @author cbartram
 */
internal class BookEntry(
    var offer: ExchangeOffer,
    val owner: ExchangeAccount,
    var group: String?,
    var limit: Int?,
    var counted: BuyLimit
) {

    /** If the item is on the exchange. An offer of one that is not keeps its place and does not trade. */
    var listed = true
}

/**
 * The open offers for one item, each side in the order in which it trades: the best price first, then the oldest.
 *
 * @author cbartram
 */
internal class OrderBook {

    private val buys = TreeSet<BookEntry>(
        compareByDescending<BookEntry> { it.offer.price }.thenBy { it.offer.id })

    private val sells = TreeSet<BookEntry>(
        compareBy<BookEntry> { it.offer.price }.thenBy { it.offer.id })

    fun side(type: OfferType): TreeSet<BookEntry> = if (type == OfferType.BUY) buys else sells
}
