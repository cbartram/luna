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
 * Placing an offer while many are open. Nothing is compared with a fixed time, since a busy or slow machine would fail
 * that by chance.
 *
 * Where placing passes over offers that cannot trade, the map lookups are counted, which do not depend on the machine:
 * there have to be a few for each placing, not one for each offer. Against gross slowdowns that look nothing up, each
 * placing also takes turns with a baseline that works on the same kind of data, so that both see the same load, and the
 * times that only a tenth of the calls of each beat are compared with wide room.
 *
 * @author cbartram
 */
internal class GrandExchangeSpeedTest {

    private var now = 0L

    /** Places offers that each take one standing offer and leave nothing open. */
    private inner class Takers(private val open: Int) {
        private val random = Random(open)
        private val exchange = GrandExchange(8, 7, { now }, { true }, { null })
        private var trader = 0
        var traded = 0
            private set

        init {
            // Buys below 100 and sells above it never meet, spread over the items.
            repeat(open) {
                val type = if (it % 2 == 0) BUY else SELL
                val price = if (type == BUY) 1 + random.nextInt(99) else 101 + random.nextInt(99)
                // Enough of them stand for every taker, also on the nearly empty exchange.
                exchange.place("bot${it / 8}", type, it / 2 % ITEMS, 100_000, price)
            }
            assertEquals(open, exchange.offers().size)
        }

        fun take() {
            val buys = trader % 2 == 0
            val result = exchange.place("taker${trader++}", if (buys) BUY else SELL, random.nextInt(ITEMS), 10,
                if (buys) 200 else 1)
            if ((result as PlaceResult.Placed).offer.filled == 10) traded++
        }
    }

    private var lookups = 0L

    private inner class CountingMap<K, V>(of: Map<K, V>) : HashMap<K, V>(of) {
        override fun get(key: K): V? {
            lookups++
            return super.get(key)
        }

        override fun containsKey(key: K): Boolean {
            lookups++
            return super.containsKey(key)
        }
    }

    /**
     * Counts from now on the lookups in the accounts, in the books and in the buy limits of the accounts that are there.
     * Those of the item list are counted by the function that stands for it.
     */
    private fun countLookups(exchange: GrandExchange) {
        fun counting(owner: Any, name: String): Map<*, *> {
            val field = owner.javaClass.getDeclaredField(name).apply { isAccessible = true }
            return CountingMap(field.get(owner) as Map<*, *>).also { field.set(owner, it) }
        }
        counting(exchange, "books")
        counting(exchange, "accounts").values.forEach { counting(it!!, "limits") }
        lookups = 0
    }

    /** A few lookups for each placing, however many offers it passes over. */
    private fun assertFewLookups() {
        val each = lookups.toDouble() / (WARMUP + SAMPLES)
        println("Map lookups for each placing: ${"%.1f".format(each)}")
        assertTrue(each <= LOOKUPS, "$each map lookups for each placing, at most $LOOKUPS")
    }

    @Test
    fun placingDoesNotSlowDownWithTheNumberOfOpenOffers() {
        val many = Takers(OPEN)
        val few = Takers(2 * ITEMS)

        val (time, baseline) = times(many::take, few::take)

        assertEquals(WARMUP + SAMPLES, many.traded)
        assertEquals(WARMUP + SAMPLES, few.traded)
        // A walk over all offers makes it well over ten times as slow.
        assertFaster("placing with 20,000 open offers over 100 items", time, "with 200", baseline, PLACING)
    }

    @Test
    fun passingOverTenThousandPausedOffersStaysFast() {
        val exchange = GrandExchange(8, 7, { now }, { true }, { lookups++; null })
        // All on one item: half of the offers are cheap sells whose owners are paused.
        repeat(OPEN) {
            val account = "bot${it / 8}"
            if (it < OPEN / 2) {
                exchange.place(account, SELL, 1, 10, 100)
                exchange.loggedOut(account, 0)
            } else {
                exchange.place(account, BUY, 1, 10, 50)
            }
        }
        now = TimeUnit.DAYS.toMillis(30)
        // Younger than every paused sell at the same price, so each taker passes all of them to reach it.
        exchange.place("seller", SELL, 1, WARMUP + SAMPLES, 100)

        var trader = 0
        var traded = 0
        countLookups(exchange)
        val (time, baseline) = times({
            val result = exchange.place("taker${trader++}", BUY, 1, 1, 100)
            if ((result as PlaceResult.Placed).offer.filled == 1) traded++
        }, offersOnly(exchange, SELL))
        assertEquals(WARMUP + SAMPLES, traded)
        assertFewLookups()
        assertFaster("passing 10,000 paused offers", time, "only reading those offers", baseline, PASSING)
    }

    @Test
    fun passingOverTenThousandOffersThatWaitForTheirLimitStaysFast() {
        val limitOfOne = { id: Int -> ItemExchangeDefinition(id, 1, Optional.empty(), false) }
        val exchange = GrandExchange(8, 7, { now }, { true }, { lookups++; limitOfOne(it) })
        // All on one item: every account has bought its one, and its offers stay at the front of the book.
        repeat(WAITING / 8) { account ->
            repeat(8) { exchange.place("bot$account", BUY, 1, if (it == 0) 100 else 10, 100) }
            exchange.place("first$account", SELL, 1, 1, 100)
        }
        assertEquals(0, exchange.leftToBuy("bot0", 1))
        // Younger than every waiting offer at the same price, so each sale passes all of them to reach one.
        repeat(WARMUP + SAMPLES) { exchange.place("young$it", BUY, 1, 1, 100) }

        var trader = 0
        var traded = 0
        countLookups(exchange)
        val (time, baseline) = times({
            val result = exchange.place("taker${trader++}", SELL, 1, 1, 100)
            if ((result as PlaceResult.Placed).offer.filled == 1) traded++
        }, offersOnly(exchange, BUY))
        assertEquals(WARMUP + SAMPLES, traded)
        assertFewLookups()
        assertFaster("passing 10,000 offers that wait for their limit", time, "only reading those offers",
            baseline, PASSING)
    }

    /**
     * The least that passing over the offers of one side of item 1 can cost: a walk over the same objects in the same
     * order, which reads of each what matching has to read.
     */
    private fun offersOnly(exchange: GrandExchange, type: OfferType): () -> Any {
        val field = GrandExchange::class.java.getDeclaredField("books").apply { isAccessible = true }
        val side = (field.get(exchange) as Map<*, *>).values.map { it as OrderBook }.single().side(type)
        return {
            var sum = 0L
            for (entry in side) {
                if (!entry.listed || entry.owner.parked || entry.owner.awaySince == now) continue
                sum += entry.offer.remaining + (entry.counted.window?.bought ?: 0L)
            }
            sum
        }
    }

    /** The times of an operation and of its baseline, which take turns, that a tenth of the calls were faster than. */
    private fun times(operation: () -> Any, baseline: () -> Any): Pair<Long, Long> {
        repeat(WARMUP) {
            operation()
            baseline()
        }
        val times = LongArray(SAMPLES)
        val baselines = LongArray(SAMPLES)
        fun time(action: () -> Any): Long {
            val start = System.nanoTime()
            action()
            return System.nanoTime() - start
        }
        repeat(SAMPLES) {
            times[it] = time(operation)
            baselines[it] = time(baseline)
        }
        times.sort()
        baselines.sort()
        return times[SAMPLES / 10] to baselines[SAMPLES / 10]
    }

    private fun assertFaster(name: String, time: Long, baselineName: String, baseline: Long, atMost: Double) {
        val times = time.toDouble() / baseline
        val text = "Time of $name: ${time / 1000} us, of $baselineName: ${baseline / 1000} us, " +
            "${"%.2f".format(times)} times"
        println(text)
        assertTrue(times < atMost, "$text, at most $atMost")
    }

    private companion object {
        const val OPEN = 20_000
        const val WAITING = 10_000
        const val ITEMS = 100
        const val WARMUP = 300
        const val SAMPLES = 601

        /** How many times as long as its baseline each may take. */
        const val PLACING = 10.0
        const val PASSING = 8.0

        const val LOOKUPS = 30.0
    }

    /** The list of bids walks only the offers to buy, so this prints what it takes with the load of the live server. */
    @Test
    fun theListOfBidsOfALiveSizedExchange() {
        val exchange = GrandExchange(8, 7, { now }, { true }, { null })
        val random = Random(600)
        repeat(4_100) {
            val buy = it < 600
            exchange.place("bot${it / 8}", if (buy) BUY else SELL, if (buy) it % 108 else it % ITEMS, 10,
                if (buy) 1 + random.nextInt(99) else 101 + random.nextInt(99))
        }
        repeat(2_000) { exchange.bids() }
        val start = System.nanoTime()
        repeat(1_000) { exchange.bids() }
        val micros = TimeUnit.NANOSECONDS.toMicros(System.nanoTime() - start) / 1_000.0
        println("bids() with 600 buys and 3500 sells: $micros microseconds")

        assertEquals(108, exchange.bids().size)
    }
}
