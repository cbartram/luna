package engine.exchange

import engine.exchange.GrandExchange.PlaceResult
import engine.exchange.OfferType.BUY
import engine.exchange.OfferType.SELL
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * Runs thousands of random operations on the Grand Exchange and, after each one, compares it with [SimpleExchange] and
 * counts every coin and item. A failure names the seed and the step.
 *
 * @author cbartram
 */
internal class GrandExchangeRandomTest {

    @Test
    fun randomOffersKeepEveryCoinAndItemAndFollowPriceAndAge() {
        for (seed in longArrayOf(1, 377, 66_000)) {
            Run(seed).run(6000)
        }
    }

    private class Run(private val seed: Long) {

        private val random = Random(seed)

        private var now = 0L

        private val exchange = GrandExchange(SLOTS, PAUSE_DAYS, { now }, { true })

        private val simple = SimpleExchange(PAUSE_DAYS)

        /** The offers as a listener knows them, from the events alone. */
        private val heard = HashMap<Long, ExchangeOffer>()

        private val trades = mutableListOf<SimpleTrade>()

        /** What owners have handed in and not yet collected, per item, with coins as item -1. */
        private val inside = HashMap<Int, Long>()

        private var tradeCount = 0

        private var tradesAtLogin = 0

        init {
            exchange.addListener { event ->
                when (event) {
                    is ExchangeEvent.Placed -> heard[event.offer.id] = event.offer
                    is ExchangeEvent.Aborted -> heard[event.offer.id] = event.offer
                    is ExchangeEvent.Traded -> with(event.trade) {
                        heard[buy.id] = buy
                        heard[sell.id] = sell
                        trades += SimpleTrade(buy.id, sell.id, quantity, price)
                    }
                    is ExchangeEvent.Collected ->
                        if (event.offer.isDone) heard.remove(event.offer.id) else heard[event.offer.id] = event.offer
                    is ExchangeEvent.Away -> {}
                }
            }
        }

        fun run(steps: Int) {
            for (step in 0 until steps) {
                val where = "seed $seed step $step"
                trades.clear()
                simple.trades.clear()
                operate(where)
                assertEquals(simple.trades, trades, where)
                tradeCount += trades.size
                val offers = exchange.offers()
                assertEquals(simple.offers.values.toList(), offers.map { it.view() }, where)
                assertEquals(offers.associateBy { it.id }, heard, where)
                checkConservation(offers, where)
                checkBooks(offers, where)
            }
            assertTrue(tradeCount > steps / 20 && tradesAtLogin > 0,
                "seed $seed made only $tradeCount trades, $tradesAtLogin of them at a login")
        }

        private fun operate(where: String) {
            val account = "bot${random.nextInt(ACCOUNTS)}"
            val offers = exchange.offers()
            when (random.nextInt(20)) {
                in 0..8 -> {
                    val type = if (random.nextBoolean()) BUY else SELL
                    val item = random.nextInt(ITEMS)
                    val quantity = 1 + random.nextInt(50)
                    val price = 90 + random.nextInt(20)
                    val result = exchange.place(account, type, item, quantity, price)
                    val placed = simple.place(account, type, item, quantity, price, SLOTS, now)
                    assertEquals(placed, result is PlaceResult.Placed, where)
                    if (placed) {
                        if (type == BUY) {
                            inside.merge(COINS, quantity.toLong() * price, Long::plus)
                        } else {
                            inside.merge(item, quantity.toLong(), Long::plus)
                        }
                    }
                }
                in 9..11 -> if (offers.isNotEmpty()) {
                    val offer = offers.random(random)
                    assertEquals(simple.abort(offer.id), exchange.abort(offer.account, offer.id), where)
                }
                in 12..15 -> offers.filter { it.readyItems > 0 || it.readyCoins > 0 }.randomOrNull(random)?.let {
                    val all = random.nextBoolean()
                    val items = if (all) it.readyItems else random.nextInt(it.readyItems + 1)
                    val coins = if (all) it.readyCoins else random.nextLong(it.readyCoins + 1)
                    if (items > 0 || coins > 0) {
                        assertTrue(exchange.collect(it.account, it.id, items, coins), where)
                        simple.collect(it.id, items, coins)
                        inside.merge(it.itemId, -items.toLong(), Long::plus)
                        inside.merge(COINS, -coins, Long::plus)
                    }
                }
                16 -> {
                    val at = now - random.nextLong(DAY * PAUSE_DAYS * 2)
                    exchange.loggedOut(account, at)
                    simple.away.putIfAbsent(account, at)
                }
                17, 18 -> {
                    exchange.loggedIn(account)
                    simple.loggedIn(account, now)
                    tradesAtLogin += trades.size
                }
                else -> now += random.nextLong(DAY)
            }
        }

        private fun checkConservation(offers: List<ExchangeOffer>, where: String) {
            val found = HashMap<Int, Long>()
            for (offer in offers) {
                found.merge(COINS, offer.heldCoins + offer.readyCoins, Long::plus)
                found.merge(offer.itemId, (offer.heldItems + offer.readyItems).toLong(), Long::plus)
            }
            for (key in inside.keys + found.keys) {
                assertEquals(inside[key] ?: 0L, found[key] ?: 0L, "$where item $key")
            }
        }

        private fun checkBooks(offers: List<ExchangeOffer>, where: String) {
            val open = offers.filter { it.state == OfferState.OPEN }
            for (item in 0 until ITEMS) {
                val buys = exchange.book(item, BUY)
                val sells = exchange.book(item, SELL)
                val order = compareBy<ExchangeOffer> { it.id }
                assertEquals(open.filter { it.itemId == item && it.type == BUY }
                    .sortedWith(compareByDescending<ExchangeOffer> { it.price }.then(order)), buys, where)
                assertEquals(open.filter { it.itemId == item && it.type == SELL }
                    .sortedWith(compareBy<ExchangeOffer> { it.price }.then(order)), sells, where)
                for (buy in buys) {
                    if (exchange.isPaused(buy.account)) continue
                    val crossing = sells.firstOrNull {
                        it.account != buy.account && it.price <= buy.price && !exchange.isPaused(it.account)
                    }
                    assertEquals(null, crossing, "$where left $buy standing")
                }
            }
        }

        private fun ExchangeOffer.view() =
            SimpleOffer(id, account, type, itemId, quantity, price, filled, coins, readyItems, readyCoins, state)
    }

    private companion object {
        const val COINS = -1
        const val SLOTS = 8
        const val PAUSE_DAYS = 7
        const val ACCOUNTS = 12
        const val ITEMS = 3
        val DAY = TimeUnit.DAYS.toMillis(1)
    }
}
