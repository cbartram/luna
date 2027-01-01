package io.luna.game.model.item.economy

import engine.bot.coordinator.skill.ScriptFixtures
import engine.exchange.ExchangePrices
import engine.exchange.GrandExchange
import engine.exchange.OfferType
import engine.exchange.OfferType.BUY
import engine.exchange.OfferType.SELL
import io.luna.game.model.World
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.def.ItemExchangeDefinition
import io.luna.game.model.item.Item
import io.luna.game.model.item.ItemContainer
import io.luna.game.model.item.ItemContainer.StackPolicy
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockConstruction
import java.util.Optional
import java.util.concurrent.TimeUnit
import java.util.function.IntFunction

/**
 * Trades of the Grand Exchange moving the guide prices, with a real exchange and a real economy.
 *
 * @author cbartram
 */
internal class ExchangePriceTest {

    private var later = 0L

    private var buyLimit: Int? = null

    private lateinit var economy: WorldEconomy

    private lateinit var exchange: GrandExchange

    @BeforeEach
    fun setUp() {
        ScriptFixtures.initialize()
        later = 0
        buyLimit = null
        economy = economy()
        exchange = exchange(economy)
    }

    private fun now() = System.currentTimeMillis() + later

    private fun economy() = WorldEconomy(mock(World::class.java, RETURNS_DEEP_STUBS), ::now).also {
        for (id in listOf(LOGS, ARROWS)) it.prices[id] = ItemPriceData(id, GUIDE, GUIDE, 10_000, 0)
    }

    private fun exchange(economy: WorldEconomy) = GrandExchange(8, 7, { now() }, { true }, IntFunction { id ->
        buyLimit?.let { ItemExchangeDefinition(id, it, Optional.empty(), false) }
    }).also { it.addUnsavedListener { event -> ExchangePrices.heard(economy, event) } }

    /** One price update of the economy. */
    private fun update(service: WorldEconomy = economy) {
        mockConstruction(BatchPriceHistorySqlTask::class.java).use {
            mockConstruction(BatchPriceUpdateSqlTask::class.java).use { service.runOneIteration() }
        }
        Thread.sleep(2)
    }

    private fun price(id: Int = LOGS) = economy.prices.getValue(id).price

    private fun samples(id: Int = LOGS) = economy.prices.getValue(id).samples

    private fun place(account: String, type: OfferType, quantity: Int, price: Int, item: Int = LOGS): Long {
        collect(account)
        return (exchange.place(account, type, item, quantity, price) as GrandExchange.PlaceResult.Placed).offer.id
    }

    private fun collect(account: String) {
        for (offer in exchange.offersOf(account)) {
            exchange.collect(account, offer.id, offer.readyItems, offer.readyCoins)
        }
    }

    /** A sell offer and a buy offer at the same price, which trade at once. */
    private fun sale(seller: String, buyer: String, quantity: Int, price: Int, item: Int = LOGS) {
        place(seller, SELL, quantity, price, item)
        place(buyer, BUY, quantity, price, item)
    }

    private fun byHand(service: WorldEconomy, seller: String, buyer: String, quantity: Int, price: Int) {
        val items = ItemContainer(28, StackPolicy.ALWAYS, -1)
        items.add(Item(LOGS, quantity))
        val coins = ItemContainer(28, StackPolicy.ALWAYS, -1)
        coins.add(Item(995, quantity * price))
        service.addTrade(CompletedTradeData(seller, buyer, items, coins))
    }

    @Test
    fun tradesAboveTheGuidePriceRaiseItAtTheNextUpdateAndTradesBelowLowerIt() {
        sale("seller", "buyer", 20, 1500)
        assertEquals(GUIDE, price())
        update()
        val raised = price()
        assertTrue(raised > GUIDE && raised <= GUIDE * 1.25, "$raised")

        sale("seller", "buyer", 20, 600)
        update()
        assertTrue(price() < raised && price() >= raised * 0.75, "${price()}")
    }

    @Test
    fun manyTradesDoNotMoveAPriceByMoreThanTheCapInOneUpdate() {
        economy.prices[LOGS] = ItemPriceData(LOGS, GUIDE, GUIDE, 0, 0)
        repeat(10) { sale("s$it", "b$it", 1000, 1900) }
        update()
        assertEquals(GUIDE * 1.25, price(), 0.001)
    }

    @Test
    fun offersThatNeverFillChangeNothing() {
        place("seller", SELL, 100, 1900)
        val id = place("buyer", BUY, 100, 600)
        place("other", BUY, 5, 5000, ARROWS_WITHOUT_PRICE)
        update()
        exchange.abort("buyer", id)
        update()

        assertEquals(GUIDE, price())
        assertEquals(10_000, samples())
        assertNull(economy.prices[ARROWS_WITHOUT_PRICE])
    }

    @Test
    fun allTradesOfTwoOffersAreOneSampleAlsoOverLaterUpdates() {
        buyLimit = 30
        place("seller", SELL, 100, 1500)
        place("buyer", BUY, 100, 1500)
        update()
        assertEquals(10_030, samples())
        val moved = price()

        // The limit is back, and the same two offers trade again.
        later += TimeUnit.HOURS.toMillis(5)
        exchange.renewBuyLimits()
        assertEquals(60, exchange.offersOf("buyer").single().filled)
        update()
        assertEquals(10_030, samples())
        assertEquals(moved, price())
    }

    @Test
    fun manySmallTradesOfTwoOffersAreOneSample() {
        repeat(100) { fill(1, 1500) }
        update()
        val whole = economy().also { byHand(it, "seller", "buyer", 100, 1500); update(it) }

        assertEquals(10_100, samples())
        assertEquals(whole.prices.getValue(LOGS).price, price(), 0.000001)
    }

    private fun fill(quantity: Int, price: Int) = economy.addExchangeTrade(ExchangeFill(LOGS, quantity, price,
        "buyer", "seller", 2, 1, true, true, now()))

    @Test
    fun anOfferThatTradesWithManyOthersIsOneSampleThatWeighsAsItsLargestPartner() {
        repeat(50) { place("s$it", SELL, 2, 1500) }
        place("big", SELL, 7, 1500)
        place("buyer", BUY, 107, 1500)
        update()

        assertEquals(10_007, samples())
    }

    @Test
    fun theOffersOfOneAccountCountTogetherForIt() {
        place("seller", SELL, 3, 1500)
        place("other", SELL, 5, 1500)
        place("seller", SELL, 4, 1500)
        place("buyer", BUY, 12, 1500)
        update()

        // 3 and 4 of one seller are more than the 5 of the other.
        assertEquals(10_007, samples())
    }

    @Test
    fun anOfferThatIsHitByManyOthersOneAfterTheOtherIsOneSampleInEachUpdate() {
        place("buyer", BUY, 100, 1500)
        repeat(5) { place("s$it", SELL, 1, 1500) }
        update()
        assertEquals(10_001, samples())
        repeat(3) { place("t$it", SELL, 1, 1500) }
        update()
        assertEquals(10_002, samples())
    }

    private fun rare(price: Double = 67_000.0) {
        economy.prices[PLATEBODY] = ItemPriceData(PLATEBODY, price, price, 1_000, 0)
    }

    @Test
    fun twentySalesOfSomethingDearTakeItsPriceMostOfTheWayToWhatTheyPaid() {
        rare()
        repeat(20) {
            sale("s$it", "b$it", 1, 100_000, PLATEBODY)
            update()
        }

        assertTrue(price(PLATEBODY) in 90_000.0..100_000.0, "${price(PLATEBODY)}")
        assertEquals(1_020, samples(PLATEBODY))
    }

    @Test
    fun oneOddSaleOfSomethingDearMovesItsPriceByNoMoreThanASixthOfTheGap() {
        rare()
        sale("seller", "buyer", 1, 130_000, PLATEBODY)
        update()

        val moved = price(PLATEBODY) - 67_000
        assertTrue(moved > 3_000 && moved <= 63_000 / 6.0, "$moved")
    }

    @Test
    fun theValueOfTwoAccountsTradingBackAndForthCountsOnceADay() {
        rare()
        sale("seller", "buyer", 1, 100_000, PLATEBODY)
        update()
        val once = price(PLATEBODY)
        repeat(3) {
            sale("buyer", "seller", 1, 100_000, PLATEBODY)
            update()
            sale("seller", "buyer", 1, 100_000, PLATEBODY)
            update()
        }

        assertTrue(price(PLATEBODY) - once < 6 * 33_000 / 154.0, "$once then ${price(PLATEBODY)}")
    }

    @Test
    fun oneSaleOfSomethingCheapBarelyMovesItsPrice() {
        economy.prices[LOGS] = ItemPriceData(LOGS, 86.0, 86.0, 1_000, 0)
        sale("seller", "buyer", 1, 40)
        update()

        assertEquals(86.0 - 46 / 154.6, price(), 0.01)
    }

    @Test
    fun aPairMovesAPriceExactlyAsFarAsByHand() {
        val hand = economy()
        repeat(4) {
            repeat(20) {
                sale("alice", "bob", 30, 1800)
                sale("bob", "alice", 30, 1800)
                byHand(hand, "alice", "bob", 30, 1800)
                byHand(hand, "bob", "alice", 30, 1800)
            }
            update()
            update(hand)
            assertEquals(hand.prices.getValue(LOGS).price, price(), 0.000001)
            assertEquals(hand.prices.getValue(LOGS).samples, samples())
        }
        assertTrue(price() > GUIDE)
    }

    @Test
    fun oneAccountGetsNoMoreThanTwoSamplesOfAnItemInAnUpdate() {
        repeat(20) { sale("alice", "b$it", 1, 1800) }
        update()
        assertEquals(10_002, samples())
    }

    @Test
    fun aTradeByHandAndOneOnTheExchangeShareTheLimitOfAPair() {
        byHand(economy, "alice", "bob", 10, 1500)
        sale("alice", "bob", 10, 1500)
        update()
        assertEquals(10_010, samples())
    }

    /** The price and samples after each of these accounts sold by hand to the buyer, or bought from the seller. */
    private fun pairsByHand(sales: List<Pair<String, String>>, quantity: Int, price: Int): ItemPriceData {
        val hand = economy()
        for ((seller, buyer) in sales) byHand(hand, seller, buyer, quantity, price)
        update(hand)
        return hand.prices.getValue(LOGS)
    }

    private fun assertAsByHand(hand: ItemPriceData) {
        assertEquals(hand.price, price(), 0.000001)
        assertEquals(hand.samples, samples())
    }

    @Test
    fun cheapSellersMeetingHighBuyOffersLowerThePrice() {
        val pairs = List(10) { "s$it" to "b$it" }
        for ((seller, buyer) in pairs) {
            place(seller, SELL, 10, 800)
            place(buyer, BUY, 10, 1000)
        }
        update()

        assertTrue(price() < GUIDE)
        assertAsByHand(pairsByHand(pairs, 10, 800))
    }

    @Test
    fun dearSellersMeetingHigherBuyOffersRaiseThePrice() {
        val pairs = List(10) { "s$it" to "b$it" }
        for ((seller, buyer) in pairs) {
            place(buyer, BUY, 10, 1200)
            place(seller, SELL, 10, 1000)
        }
        update()

        assertTrue(price() > GUIDE)
        assertAsByHand(pairsByHand(pairs, 10, 1200))
    }

    @Test
    fun aCheapSellerWhoRunsIntoAnOldHighBuyOfferCountsAtWhatWasPaid() {
        place("buyer", BUY, 30, 1900)
        place("seller", SELL, 30, 700)
        update()

        assertAsByHand(pairsByHand(listOf("seller" to "buyer"), 30, 1900))
    }

    @Test
    fun aHighBuyOfferThatManySellIntoMovesAPriceNoFurtherThanByHand() {
        place("attacker", BUY, 32, 2000)
        repeat(32) { place("s$it", SELL, 1, 700) }
        update()

        val hand = pairsByHand(List(32) { "s$it" to "attacker" }, 1, 2000)
        assertTrue(price() > GUIDE && price() <= hand.price, "${price()} ${hand.price}")
    }

    @Test
    fun placingAgainAfterAnAbortGivesAPairNothingMore() {
        repeat(20) {
            val buy = place("alice", BUY, 100, 2000)
            place("bob", SELL, 30, 2000)
            exchange.abort("alice", buy)
        }
        update()

        assertAsByHand(pairsByHand(listOf("bob" to "alice"), 30, 2000))
    }

    @Test
    fun aSmallGroupMovesAPriceAsFarAsByHand() {
        val ring = listOf("alice" to "bob", "bob" to "carol", "carol" to "alice")
        for ((seller, buyer) in ring) sale(seller, buyer, 32, 2000)
        update()

        assertAsByHand(pairsByHand(ring, 32, 2000))
    }

    @Test
    fun oneItemFarOffThePriceDoesNotMoveIt() {
        sale("alice", "bob", 1, 100_000)
        update()
        assertEquals(GUIDE, price())
        assertEquals(10_000, samples())
    }

    @Test
    fun anItemWithoutAPriceGetsOne() {
        sale("carol", "dave", 100, 500, ARROWS_WITHOUT_PRICE)
        update()

        assertTrue(economy.prices.containsKey(ARROWS_WITHOUT_PRICE))
    }

    @Test
    fun oneSampleCanHoldMoreCoinsThanAnIntegerDoes() {
        // Three buyers of 2,000,000,000 coins each, and one seller who takes all of them at once.
        repeat(3) { place("b$it", BUY, 1_000_000, 2000) }
        place("seller", SELL, 3_000_000, 700)
        assertEquals(6_000_000_000L, exchange.offersOf("seller").single().coins)
        update()

        assertTrue(price() > GUIDE)
        assertEquals(1_010_000, samples())
    }

    @Test
    fun itemsThatCannotBeTradedOrAreNoLongerDefinedDoNotStopTheUpdate() {
        assertTrue(!ItemDefinition.ALL.get(FIRE_CAPE).get().isTradeable)
        val unknown = generateSequence(20_000) { it - 1 }
            .first { ItemDefinition.isIdValid(it) && ItemDefinition.ALL.get(it).isEmpty }
        sale("alice", "bob", 1, 1000, FIRE_CAPE)
        economy.addExchangeTrade(ExchangeFill(unknown, 1, 1000, "erin", "frank", 100, 101, false, false, now()))
        sale("carol", "dave", 10, 1500)
        update()

        assertNull(economy.prices[FIRE_CAPE])
        assertNull(economy.prices[unknown])
        assertEquals(10_010, samples())
    }

    private companion object {
        const val LOGS = 1511
        const val ARROWS = 882
        const val PLATEBODY = 1127
        const val ARROWS_WITHOUT_PRICE = 884
        const val FIRE_CAPE = 6570
        const val GUIDE = 1000.0
    }
}
