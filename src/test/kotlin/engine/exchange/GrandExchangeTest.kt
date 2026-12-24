package engine.exchange

import engine.bot.coordinator.skill.ScriptFixtures
import engine.exchange.GrandExchange.PlaceResult
import engine.exchange.GrandExchange.Refusal
import engine.exchange.OfferType.BUY
import engine.exchange.OfferType.SELL
import io.luna.game.model.def.ItemExchangeDefinition
import io.luna.game.model.def.NoteDefinition
import io.luna.util.parser.impl.ItemExchangeDefinitionFileParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.TimeUnit

/**
 * Checks each rule of the Grand Exchange, with the coins and items of both sides.
 *
 * @author cbartram
 */
internal class GrandExchangeTest {

    private var now = 1_000_000L

    private val exchange = GrandExchange(8, 7, { now }, { true }, { null })

    private val trades = mutableListOf<ExchangeTrade>()

    init {
        exchange.addUnsavedListener { if (it is ExchangeEvent.Traded) trades += it.trade }
    }

    @Test
    fun aBuyerWhoOfferedMoreGetsTheDifferenceBack() {
        val sell = place("seller", SELL, 10, 100)
        val buy = place("buyer", BUY, 10, 130)

        assertOffer(buy, OfferState.FINISHED, filled = 10, coins = 1000, readyItems = 10, readyCoins = 300)
        assertOffer(sell, OfferState.FINISHED, filled = 10, coins = 1000, readyCoins = 1000)
        assertEquals(100, trades.single().price)
        assertEquals(sell.id, trades.single().first.id)
        assertEquals(now, trades.single().time)
        assertEquals(10, trades.single().quantity)
    }

    @Test
    fun aSellerWhoAskedForLessGetsMore() {
        val buy = place("buyer", BUY, 10, 130)
        val sell = place("seller", SELL, 10, 100)

        assertOffer(sell, OfferState.FINISHED, filled = 10, coins = 1300, readyCoins = 1300)
        assertOffer(buy, OfferState.FINISHED, filled = 10, coins = 1300, readyItems = 10)
        assertEquals(buy.id, trades.single().first.id)
    }

    @Test
    fun aBuyOfferTakesTheCheapestFirstAndASellOfferTheHighest() {
        val dear = place("a", SELL, 1, 90)
        val cheap = place("b", SELL, 1, 80)
        place("buyer", BUY, 1, 100)
        assertEquals(listOf(cheap.id), trades.map { it.sell.id })
        assertEquals(listOf(dear), exchange.book(ITEM, SELL))

        val low = place("c", BUY, 1, 50, item = 2)
        val high = place("d", BUY, 1, 60, item = 2)
        place("seller", SELL, 1, 40, item = 2)
        assertEquals(high.id, trades.last().buy.id)
        assertEquals(listOf(low), exchange.book(2, BUY))
    }

    @Test
    fun atTheSamePriceTheOlderOfferGoesFirst() {
        val older = place("a", SELL, 5, 100)
        val newer = place("b", SELL, 5, 100)
        place("buyer", BUY, 7, 100)
        assertEquals(listOf(older.id to 5, newer.id to 2), trades.map { it.sell.id to it.quantity })

        val olderBuy = place("c", BUY, 5, 100, item = 2)
        place("d", BUY, 5, 100, item = 2)
        place("seller", SELL, 5, 100, item = 2)
        assertEquals(olderBuy.id, trades.last().buy.id)
    }

    @Test
    fun anOfferFillsInSeveralParts() {
        val buy = place("buyer", BUY, 100, 50)
        now++
        val first = place("a", SELL, 30, 40)
        now++
        val second = place("b", SELL, 30, 50)
        assertOffer(buy, OfferState.OPEN, filled = 60, coins = 3000, readyItems = 60)
        assertEquals(2000L, current(buy).heldCoins)
        assertOffer(first, OfferState.FINISHED, filled = 30, coins = 1500, readyCoins = 1500)
        assertOffer(second, OfferState.FINISHED, filled = 30, coins = 1500, readyCoins = 1500)

        val third = place("c", SELL, 50, 20)
        assertOffer(buy, OfferState.FINISHED, filled = 100, coins = 5000, readyItems = 100)
        assertOffer(third, OfferState.OPEN, filled = 40, coins = 2000, readyCoins = 2000)
        assertEquals(10, current(third).heldItems)
    }

    @Test
    fun anAccountNeverTradesWithItself() {
        val own = place("a", SELL, 5, 10)
        val other = place("b", SELL, 5, 20)
        val buy = place("a", BUY, 5, 30)

        assertOffer(own, OfferState.OPEN)
        assertOffer(other, OfferState.FINISHED, filled = 5, coins = 100, readyCoins = 100)
        assertOffer(buy, OfferState.FINISHED, filled = 5, coins = 100, readyItems = 5, readyCoins = 50)
    }

    @Test
    fun aPausedOfferIsPassedOverAndKeepsItsPlace() {
        val old = place("away", SELL, 5, 100)
        exchange.loggedOut("away", now)
        now += DAY * 7
        val young = place("here", SELL, 5, 100)
        val buy = place("buyer", BUY, 5, 100)

        assertTrue(exchange.isPaused("away"))
        assertOffer(old, OfferState.OPEN)
        assertOffer(young, OfferState.FINISHED, filled = 5, coins = 500, readyCoins = 500)
        assertOffer(buy, OfferState.FINISHED, filled = 5, coins = 500, readyItems = 5)
        assertEquals(listOf(old), exchange.book(ITEM, SELL))

        exchange.loggedIn("away")
        val newest = place("third", SELL, 5, 100)
        place("buyer", BUY, 5, 100)
        assertEquals(old.id, trades.last().sell.id)
        assertOffer(newest, OfferState.OPEN)
    }

    @Test
    fun anAccountIsNotPausedBeforeTheDaysAreOver() {
        val sell = place("away", SELL, 1, 100)
        exchange.loggedOut("away", now)
        now += DAY * 7 - 1
        place("buyer", BUY, 1, 100)
        assertFalse(exchange.isPaused("away"))
        assertOffer(sell, OfferState.FINISHED, filled = 1, coins = 100, readyCoins = 100)
    }

    @Test
    fun aSecondLogoutDoesNotEndAPause() {
        exchange.loggedOut("away", now)
        now += DAY * 8
        exchange.loggedOut("away", now)
        assertTrue(exchange.isPaused("away"))
    }

    @Test
    fun standingOffersMeetAtTheOlderPriceWhenTheirOwnerLogsIn() {
        exchange.loggedOut("away", now)
        now += DAY * 8
        val sellFirst = place("seller", SELL, 4, 70)
        val awayBuy = place("away", BUY, 4, 100)
        val awaySell = place("away", SELL, 3, 40, item = 2)
        val buyLater = place("buyer", BUY, 3, 55, item = 2)
        assertTrue(trades.isEmpty())

        exchange.loggedIn("away")

        assertOffer(awayBuy, OfferState.FINISHED, filled = 4, coins = 280, readyItems = 4, readyCoins = 120)
        assertOffer(sellFirst, OfferState.FINISHED, filled = 4, coins = 280, readyCoins = 280)
        assertOffer(awaySell, OfferState.FINISHED, filled = 3, coins = 120, readyCoins = 120)
        assertOffer(buyLater, OfferState.FINISHED, filled = 3, coins = 120, readyItems = 3, readyCoins = 45)
    }

    @Test
    fun theOffersOfOneAccountKeepTheOrderOfTheBookWhenItLogsIn() {
        exchange.loggedOut("away", now)
        now += DAY * 8
        val low = place("away", BUY, 1, 100)
        val high = place("away", BUY, 1, 120)
        place("seller", SELL, 1, 90)

        exchange.loggedIn("away")

        assertEquals(high.id, trades.single().buy.id)
        assertEquals(120, trades.single().price)
        assertOffer(low, OfferState.OPEN)
    }

    @Test
    fun abortingReturnsWhatIsHeldAndKeepsWhatWasTraded() {
        val buy = place("buyer", BUY, 10, 100)
        val sell = place("seller", SELL, 4, 90)
        assertTrue(exchange.abort("buyer", buy.id))
        assertOffer(buy, OfferState.ABORTED, filled = 4, coins = 400, readyItems = 4, readyCoins = 600)
        assertEquals(0L, current(buy).heldCoins)
        assertFalse(exchange.abort("buyer", buy.id))
        assertFalse(exchange.abort("seller", sell.id))
        assertFalse(exchange.abort("buyer", 999))
        assertTrue(exchange.book(ITEM, BUY).isEmpty())

        val unsold = place("seller", SELL, 6, 500)
        assertTrue(exchange.abort("seller", unsold.id))
        assertOffer(unsold, OfferState.ABORTED, readyItems = 6)
    }

    @Test
    fun onlyTheOwnerCanAbortOrCollect() {
        val buy = place("buyer", BUY, 10, 100)
        place("seller", SELL, 4, 90)
        val before = current(buy)

        assertFalse(exchange.abort("seller", buy.id))
        assertFalse(exchange.collect("seller", buy.id, before.readyItems, before.readyCoins))
        assertEquals(before, current(buy))
    }

    @Test
    fun aSlotIsFreeOnceEverythingIsCollected() {
        val buy = place("buyer", BUY, 10, 100)
        place("seller", SELL, 10, 90)
        place("seller2", SELL, 1, 500)
        assertFalse(exchange.collect("buyer", buy.id, 11, 0))
        assertFalse(exchange.collect("buyer", buy.id, 0, 1))
        assertFalse(exchange.collect("buyer", buy.id, -1, 0))
        assertFalse(exchange.collect("buyer", buy.id, 0, 0))
        assertFalse(exchange.collect("buyer", buy.id, 0, -1))
        assertFalse(exchange.collect("buyer", buy.id, 1, -1))
        assertTrue(exchange.collect("buyer", buy.id, 3, 0))
        assertEquals(7, current(buy).readyItems)
        assertEquals(listOf(current(buy)), exchange.offersOf("buyer"))
        assertTrue(exchange.collect("buyer", buy.id, 7, 0))
        assertNull(exchange.offer(buy.id))
        assertTrue(exchange.offersOf("buyer").isEmpty())
        assertFalse(exchange.collect("buyer", buy.id, 1, 0))
    }

    @Test
    fun eachAccountHasItsSlots() {
        repeat(8) { assertEquals(it, place("a", SELL, 1, 100).slot) }
        assertRefused(Refusal.NO_FREE_SLOT, exchange.place("a", SELL, ITEM, 1, 100))
        assertEquals(0, place("b", SELL, 1, 100).slot)

        val third = exchange.offersOf("a")[2]
        exchange.abort("a", third.id)
        assertRefused(Refusal.NO_FREE_SLOT, exchange.place("a", SELL, ITEM, 1, 100))
        exchange.collect("a", third.id, 1, 0)
        assertEquals(2, place("a", SELL, 1, 100).slot)

        assertEquals(5, (exchange.place("c", SELL, ITEM, 1, 100, 5) as PlaceResult.Placed).offer.slot)
        for (slot in listOf(5, 8, -1)) {
            assertRefused(Refusal.SLOT_UNAVAILABLE, exchange.place("c", SELL, ITEM, 1, 100, slot))
        }
    }

    @Test
    fun anOfferIsWorthAtMostTheLargestStack() {
        for (type in OfferType.values()) {
            assertRefused(Refusal.TOO_EXPENSIVE, exchange.place("a", type, ITEM, 2, 1_073_741_824))
            assertRefused(Refusal.TOO_EXPENSIVE, exchange.place("a", type, ITEM, Int.MAX_VALUE, Int.MAX_VALUE))
            assertRefused(Refusal.QUANTITY, exchange.place("a", type, ITEM, 0, 1))
            assertRefused(Refusal.PRICE, exchange.place("a", type, ITEM, 1, 0))
        }
        assertTrue(exchange.offers().isEmpty())
        place("a", BUY, 1, Int.MAX_VALUE)
        place("b", BUY, Int.MAX_VALUE, 1, item = 2)
        assertEquals(Int.MAX_VALUE.toLong(), exchange.offersOf("b").single().heldCoins)
    }

    @Test
    fun aSellOfferCanEarnMoreThanOneStackHolds() {
        place("a", BUY, 1, Int.MAX_VALUE)
        place("b", BUY, 1, Int.MAX_VALUE)
        val sell = place("seller", SELL, 2, 1)
        assertEquals(Int.MAX_VALUE * 2L, current(sell).readyCoins)
    }

    @Test
    fun onlyListedItemsAreOfferedByDefault() {
        ScriptFixtures.initialize()
        if (ItemExchangeDefinition.ALL.getSize() == 0) {
            ItemExchangeDefinitionFileParser().run()
        }
        val real = GrandExchange(ExchangeSettings(), { now })
        assertTrue(real.place("a", SELL, 4151, 1, 100) is PlaceResult.Placed)
        // The bank note of the whip has to be known, or it is refused for being unknown.
        NoteDefinition(4152, 4151).use {
            // Coins, the Fire cape and the bank note.
            for (id in listOf(995, 6570, 4152)) {
                assertRefused(Refusal.NOT_LISTED, real.place("a", SELL, id, 1, 100))
            }
        }
    }

    private fun place(account: String, type: OfferType, quantity: Int, price: Int, item: Int = ITEM) =
        (exchange.place(account, type, item, quantity, price) as PlaceResult.Placed).offer

    private fun current(offer: ExchangeOffer) = exchange.offer(offer.id)!!

    private fun assertOffer(offer: ExchangeOffer, state: OfferState, filled: Int = 0, coins: Long = 0,
                            readyItems: Int = 0, readyCoins: Long = 0) {
        val expected = current(offer).copy(state = state, filled = filled, coins = coins, readyItems = readyItems,
            readyCoins = readyCoins)
        assertEquals(expected, current(offer))
    }

    private fun assertRefused(reason: Refusal, result: PlaceResult) =
        assertEquals(PlaceResult.Refused(reason), result)

    private companion object {
        const val ITEM = 1
        val DAY = TimeUnit.DAYS.toMillis(1)
    }
}
