package api.bot.action.trading

import engine.bot.coordinator.skill.ProductionCatalogue
import game.skill.farming.herb.HerbSeed

/**
 * Sizes ordinary market lots for repeatable skilling materials from expected turnover and actual demand.
 * Existing bids and nearby ask depth decide how much of a bot's surplus is useful on this visit.
 *
 * @author lare96
 */
internal object BotSupplyLots {
    /**
     * The smallest lot of an ordinary supply, and the depth one seller fills when nobody asks for more.
     */
    private const val ORDINARY_LOT = 50

    /**
     * The smallest lot of [HerbloreStock]. Gatherers bring home a handful at a time, and a brewer can use it.
     */
    private const val HERBLORE_LOT = 5

    /**
     * The smallest lot of herb seeds. One seed fills a patch, and most owners have no more than that.
     */
    private const val HERB_SEED_LOT = 1

    private val inputs by lazy { ProductionCatalogue.entries.flatMap { it.inputs }.toSet() }

    fun isSupply(id: Int): Boolean = BotTradeSelection.supplyPriority(id) == 2 || id in inputs

    /**
     * The fewest of an item that are worth listing. Notes count as the item they stand for.
     */
    fun minimumLot(id: Int): Int = when {
        HerbSeed.lookup(id) != null -> HERB_SEED_LOT
        id in HerbloreStock -> HERBLORE_LOT
        else -> ORDINARY_LOT
    }

    /**
     * Maximum representable coin payment; actual lot sizes depend on demand, funds and stock.
     */
    fun paymentLimit(price: Long): Int = (Int.MAX_VALUE.toLong() / price.coerceAtLeast(1L)).coerceAtLeast(1L).toInt()

    /**
     * Fills what buyers have funded, or else the depth that competing sellers have left open.
     *
     * @param minimum The smallest lot worth listing without a funded buyer, see [minimumLot].
     */
    internal fun saleQuantity(surplus: Int, limit: Int, funded: Int, listed: Int, learned: Int = 0,
                              minimum: Int = ORDINARY_LOT): Int {
        val standingDepth = maxOf(ORDINARY_LOT, funded, learned)
        val room = maxOf(funded, standingDepth - listed)
        val amount = minOf(surplus, limit, room)
        return if (amount >= minimum || funded > 0) amount.coerceAtLeast(0) else 0
    }
}
