package engine.exchange

/**
 * What the open buy offers for one item pay, as a list of them shows it.
 *
 * @param price The highest price that an offer pays now.
 * @param account The account that offers it.
 * @param otherPrice The highest price of any other account, or 0 if there is none.
 * @param quantity How many all of the offers take now.
 *
 * @author cbartram
 */
data class ExchangeBid(val itemId: Int, val price: Int, val account: String, val otherPrice: Int, val quantity: Long)
