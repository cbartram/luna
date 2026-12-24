package engine.exchange

import engine.exchange.GrandExchange.PlaceResult
import engine.exchange.OfferType.BUY
import engine.exchange.OfferType.SELL
import io.luna.game.model.def.ItemExchangeDefinition
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.Optional
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * Runs thousands of random operations on the Grand Exchange and, after each one, compares it with [SimpleExchange] and
 * counts every coin and item, with and without buy limits and the tax. Every few hundred steps the exchange is made again
 * from its files and goes on from there. A failure names the seed and the step.
 *
 * @author cbartram
 */
internal class GrandExchangeRandomTest {

    @Test
    fun randomOffersKeepEveryCoinAndItemAndFollowPriceAndAge() {
        for (seed in longArrayOf(1, 377, 66_000)) {
            Run(seed, limited = false, taxPercent = null).run(6000)
        }
    }

    @Test
    fun buyLimitsHoldAndNoCoinIsLostWithTheTaxOff() {
        for (seed in longArrayOf(2, 4151, 67_000)) {
            Run(seed, limited = true, taxPercent = null).run(6000)
        }
    }

    @Test
    fun buyLimitsHoldAndNoCoinIsLostWithTheTaxOn() {
        for (seed in longArrayOf(3, 2434, 67_001)) {
            Run(seed, limited = true, taxPercent = 2).run(6000)
        }
    }

    private class Run(private val seed: Long, private val limited: Boolean, private val taxPercent: Int?) {

        private val random = Random(seed)

        private var now = 0L

        private val disk = FakeDisk()

        private lateinit var store: ExchangeStore

        private var exchange = open()

        private val simple = SimpleExchange(PAUSE_DAYS, { definition(it) }, taxPercent)

        /** The buy limits as a listener knows them, from the events alone. */
        private val rebuilt = HashMap<Pair<String, Any>, SimpleWindow>()

        private var taxTaken = 0L

        private var renewalTrades = 0

        /** A clock that was set back can end a pause, which leaves offers standing until something matches them. */
        private var setBack = false

        /** The offers as a listener knows them, from the events alone. */
        private val heard = HashMap<Long, ExchangeOffer>()

        private val trades = mutableListOf<SimpleTrade>()

        /** What owners have handed in and not yet collected, per item, with coins as item -1. */
        private val inside = HashMap<Int, Long>()

        private var tradeCount = 0

        private var tradesAtLogin = 0

        private fun open(): GrandExchange {
            val opened = GrandExchange(SLOTS, PAUSE_DAYS, { now }, { true }, { definition(it) }, taxPercent)
            store = ExchangeStore(opened, disk, threaded = false, compactAfter = 700)
            store.load()
            opened.refresh()
            return opened
        }

        private fun write() {
            while (store.writeNext()) continue
            if (store.wantsSnapshot) store.snapshot()
            while (store.writeNext()) continue
        }

        init {
            listen()
        }

        private fun listen() {
            exchange.addUnsavedListener { event ->
                when (event) {
                    is ExchangeEvent.Placed -> heard[event.offer.id] = event.offer
                    is ExchangeEvent.Aborted -> heard[event.offer.id] = event.offer
                    is ExchangeEvent.Traded -> with(event.trade) {
                        heard[buy.id] = buy
                        heard[sell.id] = sell
                        trades += SimpleTrade(buy.id, sell.id, quantity, price, tax)
                        inside.merge(COINS, -tax, Long::plus)
                        taxTaken += tax
                        // The window has to be told before the first trade that counts against it.
                        if (definition(itemId) != null) rebuilt.getValue(buy.account to key(itemId)).bought += quantity
                    }
                    is ExchangeEvent.Collected ->
                        if (event.offer.isDone) heard.remove(event.offer.id) else heard[event.offer.id] = event.offer
                    is ExchangeEvent.LimitStarted ->
                        rebuilt[event.account to (event.group ?: event.itemId)] = SimpleWindow(event.since, 0)
                    is ExchangeEvent.LimitEnded -> rebuilt.remove(event.account to (event.group ?: event.itemId))
                    is ExchangeEvent.Away -> {}
                }
            }
        }

        fun run(steps: Int) {
            for (step in 0 until steps) {
                val where = "seed $seed step $step"
                if (step % 500 == 499) {
                    exchange = open()
                    listen()
                }
                trades.clear()
                simple.trades.clear()
                operate(where)
                write()
                assertEquals(simple.trades, trades, where)
                tradeCount += trades.size
                val offers = exchange.offers()
                assertEquals(simple.offers.values.toList(), offers.map { it.view() }, where)
                assertEquals(offers.associateBy { it.id }, heard, where)
                checkConservation(offers, where)
                checkBooks(offers, where)
                checkLimits(where)
            }
            assertTrue(tradeCount > steps / 20 && tradesAtLogin > 0,
                "seed $seed made only $tradeCount trades, $tradesAtLogin of them at a login")
            assertEquals(limited, renewalTrades > 20, "seed $seed made $renewalTrades trades when limits came back")
            assertEquals(taxPercent != null, taxTaken > 0, "seed $seed took $taxTaken coins of tax")
        }

        private fun definition(item: Int): ItemExchangeDefinition? = if (!limited) null else when (item) {
            // Two items share a limit, and the third is exempt from the tax.
            0, 1 -> ItemExchangeDefinition(item, 30, Optional.of("potion"), false)
            else -> ItemExchangeDefinition(item, 20, Optional.empty(), true)
        }

        private fun key(item: Int): Any = definition(item)?.group()?.orElse(null) ?: item

        private fun checkLimits(where: String) {
            for (account in 0 until ACCOUNTS) {
                for (item in 0 until ITEMS) {
                    val name = "bot$account"
                    val window = rebuilt[name to key(item)]?.takeIf { now - it.start < WINDOW }
                    val limit = definition(item)?.limit()
                    val left = limit?.let { it - (window?.bought ?: 0) }
                    assertEquals(left, exchange.leftToBuy(name, item), "$where $name item $item")
                    assertTrue(left == null || left >= 0, "$where $name bought past the limit of item $item")
                }
            }
        }

        private fun operate(where: String) {
            val account = "bot${random.nextInt(ACCOUNTS)}"
            val offers = exchange.offers()
            when (random.nextInt(if (limited) 26 else 20)) {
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
                    simple.loggedOut(account, at)
                }
                17, 18 -> {
                    exchange.loggedIn(account)
                    simple.loggedIn(account, now)
                    tradesAtLogin += trades.size
                }
                19 -> now += random.nextLong(DAY)
                // Only for buy limits: the clock moves by less than 4 hours, sometimes back, and half of the time
                // nothing renews the limits yet.
                else -> {
                    if (random.nextInt(3) == 0) {
                        now -= random.nextLong(WINDOW * 2)
                        setBack = true
                    } else {
                        now += random.nextLong(WINDOW)
                    }
                    if (random.nextBoolean()) {
                        exchange.renewBuyLimits()
                        simple.renew(now)
                        renewalTrades += trades.size
                    }
                }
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
                    if (exchange.isPaused(buy.account) || simple.isUsedUp(buy.account, item)) continue
                    if (setBack && buy.account in simple.away) continue
                    val crossing = sells.firstOrNull {
                        it.account != buy.account && it.price <= buy.price && !exchange.isPaused(it.account) &&
                                !(setBack && it.account in simple.away)
                    }
                    assertEquals(null, crossing, "$where left $buy standing")
                }
            }
        }

        private fun ExchangeOffer.view() =
            SimpleOffer(id, account, type, itemId, quantity, price, filled, coins, readyItems, readyCoins, state, tax)
    }

    private companion object {
        const val COINS = -1
        const val SLOTS = 8
        const val PAUSE_DAYS = 7
        const val ACCOUNTS = 12
        const val ITEMS = 3
        val DAY = TimeUnit.DAYS.toMillis(1)
        val WINDOW = TimeUnit.HOURS.toMillis(4)
    }
}
