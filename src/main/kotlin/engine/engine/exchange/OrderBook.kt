package engine.exchange

import java.util.TreeMap
import java.util.TreeSet

/**
 * The offers of one account and since when it has been logged out.
 *
 * @author cbartram
 */
internal class ExchangeAccount {

    var awaySince: Long? = null

    val slots = TreeMap<Int, BookEntry>()
}

/**
 * The place of one offer in the exchange. The value of [offer] is replaced on every change, while its id and price, which
 * order the book, stay the same.
 *
 * @author cbartram
 */
internal class BookEntry(var offer: ExchangeOffer, val owner: ExchangeAccount)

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
