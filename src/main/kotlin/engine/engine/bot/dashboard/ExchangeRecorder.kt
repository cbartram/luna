package engine.bot.dashboard

import engine.exchange.ExchangeEvent
import engine.exchange.ExchangeOffer
import engine.exchange.OfferState
import engine.exchange.OfferType
import io.luna.game.model.World
import org.apache.logging.log4j.LogManager
import java.util.concurrent.Executor

/**
 * Passes what happens on the Grand Exchange on to whoever keeps it. It hears only of changes that are on the disk, so
 * that a trade that a crash undoes never shows up. A trade between two real players is nobody's business, and a real
 * player who trades with a bot is not named. Game thread only.
 *
 * What is heard before anybody [follow]s waits, up to [MOST_WAITING] records.
 *
 * @author cbartram
 */
internal class ExchangeRecorder {

    companion object {

        /**
         * The recorder of the running world.
         */
        val live = ExchangeRecorder()

        private const val MOST_WAITING = 10_000

        private val logger = LogManager.getLogger(ExchangeRecorder::class.java)
    }

    private val waiting = ArrayDeque<(ExchangeHistory) -> Unit>()

    private var history: ExchangeHistory? = null

    private var worker: Executor? = null

    /**
     * Sends everything that waits and every later record to a history.
     *
     * @param worker Runs what may wait for the disk.
     */
    fun follow(history: ExchangeHistory, worker: Executor) {
        this.history = history
        this.worker = worker
        while (waiting.isNotEmpty()) send(waiting.removeFirst())
    }

    /**
     * Takes in a change that is on the disk, see [engine.exchange.ExchangeService.addSavedListener].
     */
    fun heard(world: World, event: ExchangeEvent) {
        try {
            record(world, event)
        } catch (e: Exception) {
            // Neither the event nor the message of the exception, which could name a real player.
            logger.warn("A change of the Grand Exchange is missing on the bot dashboard: {} at {}.", e.javaClass.name,
                e.stackTrace.firstOrNull())
        }
    }

    private fun record(world: World, event: ExchangeEvent) {
        when (event) {
            is ExchangeEvent.Traded -> {
                val trade = event.trade
                val buyer = botName(world, trade.buy.account)
                val seller = botName(world, trade.sell.account)
                if (buyer == null && seller == null) return
                val fill = FillRecord(trade.time, trade.itemId, trade.quantity, trade.price, trade.tax,
                    world.economy.peekPrice(trade.itemId), buyer, seller, trade.buy.id, trade.sell.id,
                    maxOf(0, trade.time - trade.buy.placedAt), maxOf(0, trade.time - trade.sell.placedAt),
                    trade.buy.state == OfferState.OPEN && trade.sell.state == OfferState.OPEN)
                send { it.add(fill) }
                if (trade.buy.state == OfferState.FINISHED) ended(buyer, trade.buy, trade.time, OfferRecord.FILLED)
                if (trade.sell.state == OfferState.FINISHED) ended(seller, trade.sell, trade.time, OfferRecord.FILLED)
            }
            is ExchangeEvent.Aborted ->
                ended(botName(world, event.offer.account), event.offer, event.time, OfferRecord.ABORTED)
            else -> return
        }
    }

    private fun ended(bot: String?, offer: ExchangeOffer, time: Long, reason: String) {
        if (bot == null) return
        val record = OfferRecord(time, offer.id, bot, offer.type == OfferType.BUY, offer.itemId, offer.quantity,
            offer.filled, offer.price, offer.coins, offer.tax, offer.placedAt, reason)
        send { it.add(record) }
    }

    private fun send(record: (ExchangeHistory) -> Unit) {
        val history = history
        val worker = worker
        if (history == null || worker == null) {
            if (waiting.size < MOST_WAITING) waiting += record
        } else {
            worker.execute { record(history) }
        }
    }
}

/**
 * The name of an account if it is a bot's, or `null` for a real player and for a name that nobody knows.
 */
internal fun botName(world: World, account: String): String? =
    account.takeIf { world.bots.exists(it) && world.playerMap[it]?.isBot != false }
