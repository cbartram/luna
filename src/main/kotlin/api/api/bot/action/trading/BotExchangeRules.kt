package api.bot.action.trading

import engine.exchange.ExchangeDepth
import kotlin.math.floor
import kotlin.math.roundToLong

/**
 * How the price of an offer of a bot follows supply and demand. Nothing here looks at a bot or at the world, so that the
 * bots and the simulated market of the tests price by the same rules.
 *
 * A price moves from the last price of the bot's own offer. When more is wanted than is for sale, buyers raise faster and
 * sellers wait. When more is for sale, sellers go down faster and buyers raise slowly. While neither side outweighs the
 * other, no step leaves the band around the guide price.
 *
 * @author cbartram
 */
object BotExchangeRules {

    /**
     * How an item trades.
     *
     * @property buyer What the step of a buyer is multiplied by, and [seller] that of a seller. 0 holds the price.
     */
    enum class Market(val buyer: Double, val seller: Double) {
        WANTED(2.0, 0.0),
        BALANCED(1.0, 1.0),
        GLUT(0.5, 2.0)
    }

    /**
     * What others offer to buy and to sell of one item, needs that nobody can fill among the former. The units of
     * whoever asks count on both sides, so that only what is large beside them makes an item wanted or a glut.
     */
    data class Demand(val wanted: Long, val offered: Long) {

        fun market(own: Int): Market = market(wanted + own, offered + own)

        /**
         * The most that a bid goes to: [BAND] percent over the guide price while the item is balanced and on sale, and
         * [mostBid] whatever else holds.
         */
        fun bidLimit(guide: Long, own: Int, shift: Double = 0.0): Long =
            if (offered > 0L && market(own) == Market.BALANCED) {
                minOf(percentOf(guide, 100.0 + BAND + shift), mostBid(guide))
            } else mostBid(guide)

        /**
         * The least that an ask goes to: [BAND] percent under the guide price while the item is balanced and somebody
         * wants it.
         */
        fun askLimit(guide: Long, own: Int, shift: Double = 0.0): Long =
            if (wanted > 0L && market(own) == Market.BALANCED) percentOf(guide, 100.0 - BAND + shift) else 1L

        /**
         * By how many percent the prices of a balanced item lean towards what it usually costs: [pull], or nothing.
         */
        fun shift(guide: Long, usual: Long, own: Int, pull: Double = PULL): Double = when {
            usual < 1 || guide == usual || market(own) != Market.BALANCED -> 0.0
            guide > usual -> -pull
            else -> pull
        }

        private fun percentOf(guide: Long, percent: Double) = (guide * percent / 100.0).roundToLong()
    }

    /** How many times one side has to be larger than the other for an item to be wanted or in a glut. */
    private const val MORE = 2L

    /** How many percent off the guide price the steps of a balanced item go at most. */
    const val BAND = 10

    /** How many times the guide price a bid goes to at most, whatever the item is wanted. */
    const val MOST_BID = 2L

    fun mostBid(guide: Long): Long = guide.coerceIn(1L, Long.MAX_VALUE / MOST_BID) * MOST_BID

    /** By how many percent the prices of a balanced item lean towards what it usually costs. */
    const val PULL = 3.0

    /** How many percent above its old price a bid goes at most in one visit, however long the bot was away. */
    const val MOST_UP = 50

    /** How many percent below its old price a sale goes at most in one visit. */
    const val MOST_DOWN = 33

    /** How many percent more a new sale asks while the item is wanted. */
    const val SCARCE_PERCENT = 10.0

    /** How the item trades with [wanted] units in offers to buy and [offered] units in offers to sell. */
    fun market(wanted: Long, offered: Long): Market = when {
        wanted > offered * MORE -> Market.WANTED
        offered > wanted * MORE -> Market.GLUT
        else -> Market.BALANCED
    }

    /**
     * How many steps are due for an offer that has not traded for [age]: one for each [wait] that has passed, at most
     * [most].
     */
    fun steps(age: Long, wait: Long, most: Int): Int = (age / wait.coerceAtLeast(1L)).coerceIn(0L, most.toLong()).toInt()

    /** The bid after [steps] of [percent] each, multiplied by [factor]. */
    fun raise(price: Long, percent: Double, factor: Double, steps: Int): Long {
        if (steps < 1 || factor <= 0.0) return price
        var next = price
        repeat(steps) { next = maxOf(next + 1, (next * (1.0 + percent * factor / 100.0)).roundToLong()) }
        return minOf(next, maxOf(price + 1, price * (100 + MOST_UP) / 100))
    }

    /** The asking price after [steps], each of which undoes one of [raise]. */
    fun lower(price: Long, percent: Double, factor: Double, steps: Int): Long {
        if (steps < 1 || factor <= 0.0) return price
        var next = price
        repeat(steps) { next = minOf(next - 1, (next / (1.0 + percent * factor / 100.0)).roundToLong()) }
        return maxOf(next, minOf(price - 1, (price * (100 - MOST_DOWN) + 99) / 100), 1L)
    }

    /** The lowest price that any bot asks or bids for an item that costs [usual] in a new world. */
    fun floorOf(usual: Long, limit: Int): Long = if (usual < 1) 1L else (usual + limit - 1) / limit

    /** The highest such price. */
    fun capOf(usual: Long, limit: Int): Long = if (usual < 1) Int.MAX_VALUE.toLong() else
        minOf(usual * limit, Int.MAX_VALUE.toLong())

    /** The most that a bot with [coins] has in its offer for one item. */
    fun share(coins: Long, share: Double): Long = floor(coins * share).toLong()

    /**
     * The price above [price] at which [depth], the offers to sell that a buyer can afford, has at least half of
     * [quantity], or `null`.
     */
    fun meetsSeller(depth: ExchangeDepth?, price: Long, quantity: Int): Int? =
        depth?.let { found -> found.worst.takeIf { it > price && found.quantity >= quantity - quantity / 2 } }

    /** The price below [price] at which [depth], the offers to buy that a seller takes, has at least half of a lot. */
    fun meetsBuyer(depth: ExchangeDepth?, price: Long, quantity: Int): Int? =
        depth?.let { found -> found.worst.takeIf { it < price && found.quantity >= quantity - quantity / 2 } }
}
