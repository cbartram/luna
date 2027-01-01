package engine.exchange

import engine.exchange.ExchangeDepth.Level
import engine.exchange.OfferType.BUY
import engine.exchange.OfferType.SELL
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * Checks what an account is told that it could trade at once.
 *
 * @author cbartram
 */
internal class GrandExchangeDepthTest {

    private companion object {
        const val ITEM = 2
        const val DAY = 24 * 60 * 60_000L
    }

    private var now = 1_000_000L

    private val exchange = ExchangeFixtures.exchange({ now })

    private fun place(account: String, type: OfferType, quantity: Int, price: Int) =
        exchange.place(account, type, ITEM, quantity, price)

    @Test
    fun theBestPricesComeFirstAndStopAtTheLimit() {
        place("a", SELL, 5, 110)
        place("b", SELL, 2, 100)
        place("c", SELL, 3, 100)
        place("d", SELL, 9, 111)

        val depth = exchange.depth(ITEM, SELL, "buyer", 110)!!

        assertEquals(listOf(Level(100, 5), Level(110, 5)), depth.levels)
        assertEquals(10, depth.quantity)
        assertEquals(110, depth.worst)
    }

    @Test
    fun anAccountCountsForNoMoreThanItCanBuyOfTheItem() {
        val limit = checkNotNull(exchange.buyLimit(ITEM))
        place("a", SELL, limit * 10, 100)
        place("a", SELL, limit * 10, 101)
        place("b", SELL, 3, 100)
        place("c", BUY, limit * 10, 50)

        assertEquals(limit + 3L, exchange.units(ITEM, SELL, "buyer", 200))
        assertEquals(limit.toLong(), exchange.units(ITEM, BUY, "seller", 1))
    }

    @Test
    fun aSellerIsToldWhoPaysAtLeastItsLimit() {
        place("a", BUY, 5, 90)
        place("b", BUY, 2, 95)
        place("c", BUY, 3, 80)

        assertEquals(listOf(Level(95, 2), Level(90, 5)), exchange.depth(ITEM, BUY, "seller", 85)!!.levels)
    }

    @Test
    fun noMoreIsCountedThanIsAskedFor() {
        place("a", SELL, 5, 100)
        place("b", SELL, 5, 101)

        assertEquals(listOf(Level(100, 5), Level(101, 1)), exchange.depth(ITEM, SELL, "buyer", 200, 6)!!.levels)
        assertNull(exchange.depth(ITEM, SELL, "buyer", 200, 0))
    }

    @Test
    fun ownOffersAndThoseOfAccountsThatAreAwayDoNotCount() {
        place("buyer", SELL, 5, 100)
        assertNull(exchange.depth(ITEM, SELL, "buyer", 200))

        place("away", SELL, 5, 100)
        assertEquals(5, exchange.depth(ITEM, SELL, "buyer", 200)!!.quantity)
        exchange.loggedOut("away", now)
        now += ExchangeFixtures.PAUSE_DAYS * DAY

        assertNull(exchange.depth(ITEM, SELL, "buyer", 200))
    }

    @Test
    fun aBuyerCountsForWhatItsLimitLeaves() {
        val limit = exchange.buyLimit(ITEM)!!
        place("buyer", BUY, limit + 7, 100)
        assertEquals(limit, exchange.depth(ITEM, BUY, "seller", 1)!!.quantity)

        place("other", SELL, limit, 100)

        assertNull(exchange.depth(ITEM, BUY, "seller", 1))
    }

    @Test
    fun anOfferForAllOfItTradesAtOnce() {
        place("a", SELL, 5, 100)
        place("b", SELL, 5, 107)
        val depth = exchange.depth(ITEM, SELL, "buyer", 110)!!

        place("buyer", BUY, depth.quantity, depth.worst)

        val bought = exchange.offersOf("buyer").single()
        assertEquals(OfferState.FINISHED, bought.state)
        assertEquals(5 * 100L + 5 * 107L, bought.coins)
        assertNull(exchange.depth(ITEM, SELL, "again", 110))
    }

    @Test
    fun bidsGiveTheBestPriceAndTheBestOfAnotherAccount() {
        place("a", BUY, 5, 90)
        place("a", BUY, 2, 85)
        place("b", BUY, 3, 60)
        place("c", SELL, 1, 200)

        assertEquals(mapOf(ITEM to ExchangeBid(ITEM, 90, "a", 60, 10)), exchange.bids())
    }

    @Test
    fun itemsThatNobodyBuysHaveNoBid() {
        place("a", SELL, 5, 100)

        assertEquals(emptyMap<Int, ExchangeBid>(), exchange.bids())
    }
}
