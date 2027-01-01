package engine.bot.coordinator

import api.bot.action.trading.BotExchangeBasket
import api.bot.action.trading.BotExchangeSelling
import api.bot.action.trading.BotTradeIntentions
import api.bot.action.trading.NativeOutputDemand
import game.bot.scripts.BarrowsBotScript
import game.content.barrows.BarrowsBrother
import game.content.barrows.BarrowsRewardData
import io.luna.game.model.mob.bot.Bot
import kotlin.time.Duration.Companion.milliseconds

/**
 * Buy offers of the exchange for Barrows pieces: which of them a bot can go for, its share in them for one visit, and
 * what a visit brings.
 *
 * @author cbartram
 */
internal object BarrowsOrders {

    /** The ticks that a visit usually takes, which the worth of its chest is spread over. */
    private const val VISIT_TICKS = 3_000.0

    /** The chance that a chest with all six brothers dead holds one given piece: seven rolls of 1 in 102 for 24. */
    private const val PIECE_CHANCE = 7.0 / 102.0 / 24.0

    /** The time that the sale after a visit takes. */
    private const val SALE_MILLIS = 10 * 60_000L

    private val pieces: List<Int> by lazy { BarrowsBrother.entries.flatMap { BarrowsRewardData.uniqueItems.getValue(it) } }

    /**
     * The pieces with open buy offers that this bot can take on: nobody else holds all of them, the bot does not want
     * to wear the piece and it stays long enough to sell it. It is empty while the exchange is closed, and draws no
     * random number.
     */
    fun wanted(bot: Bot, now: Long = System.currentTimeMillis()): List<Int> {
        val bids = NativeOutputDemand.exchangeBids(bot)
        val bid = pieces.filter { it in bids }
        if (bid.isEmpty() || !NativeOutputDemand.takesPart(bot) ||
            BotExchangeSelling.leavingSoon(bot, now + BarrowsBotScript.VISIT_TIME + SALE_MILLIS)) return emptyList()
        return bid.filter { id ->
            val orders = NativeOutputDemand.orders(bot, id) ?: return@filter false
            orders.quantity > NativeOutputDemand.deskPromised(bot.world, id, now) && OrderOutings.forSale(bot, id) &&
                !BotTradeIntentions.wouldRetainFirstEquipment(bot, id)
        }
    }

    /** Takes on one of each piece of [wanted], while the bot has a slot to sell it in. */
    fun take(bot: Bot, wanted: List<Int>): BotExchangeBasket? =
        BotExchangeBasket.take(bot, wanted.associateWith { 1 }, BarrowsBotScript.VISIT_TIME.milliseconds)

    /** What a visit brings in coins a tick by the pieces of [wanted] that its chest may hold. */
    fun rate(bot: Bot, wanted: List<Int>): Double {
        val bids = NativeOutputDemand.exchangeBids(bot)
        return wanted.sumOf { id ->
            PIECE_CHANCE * NativeOutputDemand.huntPrice(bot, id, bids[id]?.price?.toLong() ?: 0L)
        } / VISIT_TICKS
    }
}
