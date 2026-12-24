package engine.exchange

import engine.bot.coordinator.skill.ScriptFixtures
import engine.exchange.GrandExchange.PlaceResult
import engine.exchange.OfferType.BUY
import engine.exchange.OfferType.SELL
import io.luna.game.model.def.ItemExchangeDefinition
import io.luna.util.parser.impl.ItemExchangeDefinitionFileParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.util.Optional
import java.util.concurrent.TimeUnit

/**
 * Checks the 4 hour buy limits of the Grand Exchange.
 *
 * @author cbartram
 */
internal class GrandExchangeBuyLimitTest {

    private var now = 1_000_000L

    private val exchange = exchange()

    private val trades = mutableListOf<ExchangeTrade>()

    @Test
    fun anOfferStopsAtTheLimitAndGoesOnFourHoursAfterTheFirstItem() {
        listen()
        val buy = place("buyer", BUY, 25, 100)
        now += HOUR
        val sell = place("seller", SELL, 4, 100)
        val first = now
        now += HOUR
        place("seller", SELL, 30, 100)
        assertEquals(10, current(buy).filled)
        assertEquals(0, exchange.leftToBuy("buyer", ITEM))
        assertEquals(4, current(sell).filled)

        now = first + WINDOW - 1
        exchange.renewBuyLimits()
        assertEquals(10, current(buy).filled)

        now++
        assertEquals(10, exchange.leftToBuy("buyer", ITEM))
        exchange.renewBuyLimits()
        assertEquals(20, current(buy).filled)
        assertEquals(now, trades.last().time)

        // The next 4 hours began with that trade.
        now += WINDOW - 1
        exchange.renewBuyLimits()
        assertEquals(20, current(buy).filled)
        now++
        exchange.renewBuyLimits()
        assertEquals(OfferState.FINISHED, current(buy).state)
        assertEquals(5, exchange.leftToBuy("buyer", ITEM))
    }

    @Test
    fun aWaitingOfferBlocksNobody() {
        val waiting = place("first", BUY, 20, 100)
        place("seller", SELL, 10, 100)
        val younger = place("second", BUY, 5, 100)
        val sell = place("seller", SELL, 5, 100)

        assertEquals(10, current(waiting).filled)
        assertEquals(5, current(younger).filled)
        assertEquals(5, current(sell).filled)
        assertEquals(listOf(waiting.id), exchange.book(ITEM, BUY).map { it.id })
    }

    @Test
    fun aWaitingOfferIsFirstAgainBeforeANewOneArrives() {
        val waiting = place("first", BUY, 20, 100)
        place("seller", SELL, 10, 100)
        val standing = place("seller", SELL, 5, 100)
        assertEquals(0, current(standing).filled)

        now += WINDOW
        val newer = place("second", BUY, 5, 100)

        assertEquals(15, current(waiting).filled)
        assertEquals(0, current(newer).filled)
    }

    @Test
    fun offersOfOneAccountAndGroupShareOneLimit() {
        val four = place("buyer", BUY, 8, 100, item = DOSE_4)
        val three = place("buyer", BUY, 8, 100, item = DOSE_3)
        place("seller", SELL, 8, 100, item = DOSE_4)
        place("seller", SELL, 8, 100, item = DOSE_3)

        assertEquals(8, current(four).filled)
        assertEquals(2, current(three).filled)
        assertEquals(0, exchange.leftToBuy("buyer", DOSE_4))
        assertEquals(10, exchange.leftToBuy("other", DOSE_4))
        assertEquals(10, exchange.leftToBuy("buyer", ITEM))

        now += WINDOW
        exchange.renewBuyLimits()
        assertEquals(8, current(three).filled)
        assertEquals(4, exchange.leftToBuy("buyer", DOSE_4))
    }

    @Test
    fun sellingHasNoLimit() {
        place("buyer", BUY, 10, 100)
        place("other", BUY, 10, 100)
        place("third", BUY, 10, 100)
        val sell = place("seller", SELL, 30, 100)

        assertEquals(OfferState.FINISHED, current(sell).state)
        assertEquals(10, exchange.leftToBuy("seller", ITEM))
    }

    @Test
    fun anAbortedRestDoesNotCount() {
        val buy = place("buyer", BUY, 10, 100)
        place("seller", SELL, 3, 100)
        exchange.abort("buyer", buy.id)

        assertEquals(7, exchange.leftToBuy("buyer", ITEM))
    }

    @Test
    fun offersThatAreFreedTogetherTradeByPriceAndAge() {
        for (account in listOf("a", "b", "c")) {
            place(account, BUY, 10, 200)
            place("s$account", SELL, 10, 200)
        }
        listen()
        val cheap = place("a", BUY, 5, 100)
        val old = place("b", BUY, 5, 150)
        val young = place("c", BUY, 5, 150)
        place("seller", SELL, 7, 90)
        assertEquals(emptyList<ExchangeTrade>(), trades)

        // Days later, as after a restart.
        now += TimeUnit.DAYS.toMillis(5)
        exchange.renewBuyLimits()

        assertEquals(listOf(old.id to 5, young.id to 2), trades.map { it.buy.id to it.quantity })
        assertEquals(listOf(150, 150), trades.map { it.price })
        assertEquals(0, current(cheap).filled)
    }

    @Test
    fun aClockThatIsSetBackGivesNothingBack() {
        val buy = place("buyer", BUY, 25, 100)
        place("seller", SELL, 25, 100)
        val start = now

        now -= TimeUnit.DAYS.toMillis(3)
        exchange.renewBuyLimits()
        assertEquals(10, current(buy).filled)
        assertEquals(0, exchange.leftToBuy("buyer", ITEM))
        // Trades of others begin windows that end before the one above.
        place("other", BUY, 10, 100, item = DOSE_4)
        place("seller", SELL, 10, 100, item = DOSE_4)
        now += WINDOW
        exchange.renewBuyLimits()
        assertEquals(10, exchange.leftToBuy("other", DOSE_4))
        assertEquals(10, current(buy).filled)

        now = start + WINDOW
        exchange.renewBuyLimits()
        assertEquals(20, current(buy).filled)
    }

    @Test
    fun aPausedOfferStaysOutWhenItsLimitIsBack() {
        val buy = place("buyer", BUY, 20, 100)
        place("seller", SELL, 20, 100)
        exchange.loggedOut("buyer", now - TimeUnit.DAYS.toMillis(7))
        now += WINDOW
        exchange.renewBuyLimits()
        assertEquals(10, current(buy).filled)

        exchange.loggedIn("buyer")
        assertEquals(20, current(buy).filled)
    }

    @Test
    fun aLimitThatIsDueAtALoginGoesBackFirstSoThatTheBestBidStillWins() {
        val low = place("a", BUY, 20, 100)
        place("seller", SELL, 10, 100)
        exchange.loggedOut("away", now - TimeUnit.DAYS.toMillis(7))
        val paused = place("away", SELL, 5, 100)
        val high = place("b", BUY, 5, 150)
        assertEquals(0, current(paused).filled)

        now += WINDOW
        exchange.loggedIn("away")

        assertEquals(5, current(high).filled)
        assertEquals(10, current(low).filled)
    }

    @Test
    fun listenersHearWhenTheFourHoursStartAndEnd() {
        val heard = mutableListOf<ExchangeEvent>()
        exchange.addUnsavedListener {
            if (it is ExchangeEvent.LimitStarted || it is ExchangeEvent.LimitEnded || it is ExchangeEvent.Traded) {
                heard += it
            }
        }
        val start = now
        place("buyer", BUY, 10, 100, item = DOSE_3)
        place("seller", SELL, 10, 100, item = DOSE_3)
        now = start + WINDOW + HOUR
        exchange.renewBuyLimits()
        // The clock is set back into the 4 hours that have ended.
        now = start + HOUR
        assertEquals(10, exchange.leftToBuy("buyer", DOSE_3))
        place("buyer", BUY, 10, 100, item = DOSE_4)
        place("seller", SELL, 10, 100, item = DOSE_4)

        val expected = listOf(
            ExchangeEvent.LimitStarted("buyer", DOSE_3, "potion", start),
            "traded",
            ExchangeEvent.LimitEnded("buyer", DOSE_3, "potion"),
            ExchangeEvent.LimitStarted("buyer", DOSE_4, "potion", start + HOUR),
            "traded")
        assertEquals(expected, heard.map { if (it is ExchangeEvent.Traded) "traded" else it })
    }

    @Test
    fun theMultiplierScalesTheLimit() {
        assertEquals(10, exchange().buyLimit(ITEM))
        assertEquals(25, exchange(2.5).buyLimit(ITEM))
        // Exactly 7, which floating point arithmetic on 10 times 0.7 need not give.
        assertEquals(7, exchange(0.7).buyLimit(ITEM))
        assertEquals(1, exchange(0.0001).buyLimit(ITEM))
        assertEquals(Int.MAX_VALUE, exchange(1.0e300).buyLimit(ITEM))
        assertNull(exchange().buyLimit(UNLIMITED))
        assertNull(exchange().leftToBuy("buyer", UNLIMITED))
        for (bad in doubleArrayOf(0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY)) {
            assertThrows(IllegalArgumentException::class.java) { exchange(bad) }
        }
    }

    @Test
    fun allDosesOfAPrayerPotionShareTheShippedLimit() {
        ScriptFixtures.initialize()
        if (ItemExchangeDefinition.ALL.getSize() == 0) {
            ItemExchangeDefinitionFileParser().run()
        }
        val real = GrandExchange(ExchangeSettings(), { now })
        val limit = real.buyLimit(2434)!!
        real.place("seller", SELL, 139, limit, 1)
        real.place("buyer", BUY, 139, limit, 1)

        assertEquals(0, real.leftToBuy("buyer", 2434))
        val four = real.place("buyer", BUY, 2434, 1, 100) as PlaceResult.Placed
        real.place("seller", SELL, 2434, 1, 100)
        assertEquals(0, real.offer(four.offer.id)!!.filled)
    }

    @Test
    fun aUsedUpLimitIsListedUntilItIsBack() {
        place("seller", SELL, 9, 100)
        place("buyer", BUY, 9, 100)
        assertEquals(emptyList<UsedUpLimit>(), exchange.usedUpLimits("buyer"))

        val first = now
        place("seller", SELL, 1, 100)
        place("buyer", BUY, 1, 100)
        assertEquals(listOf(UsedUpLimit(ITEM, 10, 10, first + WINDOW)), exchange.usedUpLimits("buyer"))
        assertEquals(emptyList<UsedUpLimit>(), exchange.usedUpLimits("seller"))

        now = first + WINDOW
        assertEquals(emptyList<UsedUpLimit>(), exchange.usedUpLimits("buyer"))
    }

    private fun exchange(multiplier: Double = 1.0) = GrandExchange(8, 7, { now }, { true }, { item ->
        when (item) {
            ITEM -> ItemExchangeDefinition(item, 10, Optional.empty(), false)
            DOSE_4, DOSE_3 -> ItemExchangeDefinition(item, 10, Optional.of("potion"), false)
            else -> null
        }
    }, buyLimitMultiplier = multiplier)

    private fun listen() = exchange.addUnsavedListener { if (it is ExchangeEvent.Traded) trades += it.trade }

    private fun place(account: String, type: OfferType, quantity: Int, price: Int, item: Int = ITEM) =
        (exchange.place(account, type, item, quantity, price) as PlaceResult.Placed).offer

    private fun current(offer: ExchangeOffer) = exchange.offer(offer.id)!!

    private companion object {
        const val ITEM = 1
        const val DOSE_4 = 2
        const val DOSE_3 = 3
        const val UNLIMITED = 4
        val HOUR = TimeUnit.HOURS.toMillis(1)
        val WINDOW = HOUR * 4
    }
}
