package engine.exchange

/**
 * The side of an [ExchangeOffer].
 *
 * @author cbartram
 */
enum class OfferType {
    BUY,
    SELL
}

/**
 * Where an [ExchangeOffer] stands.
 *
 * @author cbartram
 */
enum class OfferState {
    /** It can still trade. */
    OPEN,

    /** All of it has traded. */
    FINISHED,

    /** Its owner ended it before all of it had traded. */
    ABORTED
}

/**
 * One offer on the Grand Exchange at one moment. It never changes: [GrandExchange] makes a new one for every change, so
 * a value that was handed out keeps describing the moment it was taken.
 *
 * What the offer still holds ([heldCoins] and [heldItems]) is separate from what is ready to collect ([readyCoins] and
 * [readyItems]).
 *
 * @param id A number that only goes up, so of two offers the one with the lower id was there first.
 * @param account The canonical username of the owner.
 * @param itemId The unnoted id of the item.
 * @param quantity How many are to be bought or sold.
 * @param price The most paid, or the least taken, for each item. [quantity] times this fits in an `Int`.
 * @param slot Which of the owner's slots the offer is in, from 0.
 * @param placedAt When the offer was placed, in milliseconds.
 * @param filled How many have traded.
 * @param coins The coins that traded: what a buyer paid, or what a seller was given after tax.
 * @param readyItems The items that wait to be collected.
 * @param readyCoins The coins that wait to be collected. A sell offer can earn more than one stack holds.
 * @param tax The sales tax taken from a sell offer, which together with [coins] is what its buyers paid. 0 for a buy
 * offer.
 * @author cbartram
 */
data class ExchangeOffer(
    val id: Long,
    val account: String,
    val type: OfferType,
    val itemId: Int,
    val quantity: Int,
    val price: Int,
    val slot: Int,
    val placedAt: Long,
    val filled: Int = 0,
    val coins: Long = 0,
    val readyItems: Int = 0,
    val readyCoins: Long = 0,
    val state: OfferState = OfferState.OPEN,
    val tax: Long = 0
) {

    /**
     * How many have not traded.
     */
    val remaining: Int
        get() = quantity - filled

    /**
     * The coins that an open buy offer holds for what it has not bought yet.
     */
    val heldCoins: Long
        get() = if (state == OfferState.OPEN && type == OfferType.BUY) remaining.toLong() * price else 0L

    /**
     * The items that an open sell offer has not sold yet.
     */
    val heldItems: Int
        get() = if (state == OfferState.OPEN && type == OfferType.SELL) remaining else 0

    /**
     * If the offer has ended and nothing is left to collect. Such an offer is gone from the exchange and its slot is
     * free.
     */
    val isDone: Boolean
        get() = state != OfferState.OPEN && readyItems == 0 && readyCoins == 0L
}

/**
 * A buy limit of which an account has nothing left until [resetsAt], in milliseconds. [itemId] is the item whose
 * purchase started it.
 *
 * @author cbartram
 */
data class UsedUpLimit(val itemId: Int, val limit: Int, val bought: Long, val resetsAt: Long)

/**
 * An offer that finished, or was aborted after a part had traded, as it was at [time].
 *
 * @author cbartram
 */
data class FinishedOffer(val offer: ExchangeOffer, val time: Long)
