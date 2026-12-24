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
 * Times placing an offer while 20,000 are open. The median of many calls is compared, so that a pause of the machine does
 * not fail the test.
 *
 * @author cbartram
 */
internal class GrandExchangeSpeedTest {

    private var now = 0L

    @Test
    fun placingWithManyOpenOffersTakesUnderAMillisecond() {
        val random = Random(20_000)
        val exchange = GrandExchange(8, 7, { now }, { true }, { null })
        // Buys below 100 and sells above it never meet, spread over 100 items.
        repeat(OPEN) {
            val type = if (it % 2 == 0) BUY else SELL
            val price = if (type == BUY) 1 + random.nextInt(99) else 101 + random.nextInt(99)
            exchange.place("bot${it / 8}", type, random.nextInt(100), 10, price)
        }
        assertEquals(OPEN, exchange.offers().size)

        var trader = 0
        var traded = 0
        val median = median {
            // Takes one standing offer and places nothing that stays.
            val buys = trader % 2 == 0
            val result = exchange.place("taker${trader++}", if (buys) BUY else SELL, random.nextInt(100), 10,
                if (buys) 200 else 1)
            if ((result as PlaceResult.Placed).offer.filled == 10) traded++
        }
        assertEquals(WARMUP + SAMPLES, traded)
        report("20,000 open offers over 100 items", median)
        assertTrue(median < MILLISECOND, "Median was $median ns")
    }

    @Test
    fun passingOverTenThousandPausedOffersStaysFast() {
        val exchange = GrandExchange(8, 7, { now }, { true }, { null })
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
        val median = median {
            val result = exchange.place("taker${trader++}", BUY, 1, 1, 100)
            if ((result as PlaceResult.Placed).offer.filled == 1) traded++
        }
        assertEquals(WARMUP + SAMPLES, traded)
        report("10,000 paused offers in the way", median)
        // Far more than any market should hold, so a slower machine gets some room.
        assertTrue(median < 3 * MILLISECOND, "Median was $median ns")
    }

    @Test
    fun passingOverTenThousandOffersThatWaitForTheirLimitStaysFast() {
        val limitOfOne = { id: Int -> ItemExchangeDefinition(id, 1, Optional.empty(), false) }
        val exchange = GrandExchange(8, 7, { now }, { true }, { limitOfOne(it) })
        // All on one item: every account has bought its one, and its offers stay at the front of the book.
        repeat(OPEN / 8) { account ->
            repeat(8) { exchange.place("bot$account", BUY, 1, if (it == 0) 100 else 10, 100) }
            exchange.place("first$account", SELL, 1, 1, 100)
        }
        assertEquals(0, exchange.leftToBuy("bot0", 1))
        // Younger than every waiting offer at the same price, so each sale passes all of them to reach one.
        repeat(WARMUP + SAMPLES) { exchange.place("young$it", BUY, 1, 1, 100) }

        var trader = 0
        var traded = 0
        val median = median {
            val result = exchange.place("taker${trader++}", SELL, 1, 1, 100)
            if ((result as PlaceResult.Placed).offer.filled == 1) traded++
        }
        assertEquals(WARMUP + SAMPLES, traded)
        report("about 10,000 offers waiting for their limit in the way", median)
        // Well under a millisecond alone, but several beside other tests while the code is still being compiled.
        assertTrue(median < 10 * MILLISECOND, "Median was $median ns")
    }

    private fun median(operation: () -> Unit): Long {
        repeat(WARMUP) { operation() }
        val times = LongArray(SAMPLES) {
            val start = System.nanoTime()
            operation()
            System.nanoTime() - start
        }
        times.sort()
        return times[SAMPLES / 2]
    }

    private fun report(name: String, median: Long) = println("Median time to place with $name: ${median / 1000} us")

    private companion object {
        const val OPEN = 20_000
        const val WARMUP = 500
        const val SAMPLES = 1001
        val MILLISECOND = TimeUnit.MILLISECONDS.toNanos(1)
    }
}
