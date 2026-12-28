package engine.exchange

/**
 * What an account could trade at one moment with the offers that stand on one side of an item, see [GrandExchange.depth].
 *
 * @param levels The prices at which something stands, the best one first, and how much there is at each. Never empty.
 * @author cbartram
 */
data class ExchangeDepth(val levels: List<Level>) {

    /**
     * How many stand there at one price.
     */
    data class Level(val price: Int, val quantity: Int)

    /**
     * How many can trade in all.
     */
    val quantity: Int
        get() = levels.sumOf { it.quantity }

    /**
     * The price of the last one, which an offer needs to trade with all of them.
     */
    val worst: Int
        get() = levels.last().price
}
