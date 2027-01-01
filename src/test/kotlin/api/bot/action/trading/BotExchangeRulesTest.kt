package api.bot.action.trading

import api.bot.action.trading.BotExchangeRules.Market
import engine.exchange.ExchangeDepth
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The rules by which the prices of bots follow supply and demand.
 *
 * @author cbartram
 */
internal class BotExchangeRulesTest {

    @Test
    fun anItemIsWantedOrInAGlutWhenOneSideIsTwiceTheOther() {
        assertEquals(Market.BALANCED, BotExchangeRules.market(0, 0))
        assertEquals(Market.BALANCED, BotExchangeRules.market(20, 10))
        assertEquals(Market.WANTED, BotExchangeRules.market(21, 10))
        assertEquals(Market.BALANCED, BotExchangeRules.market(10, 20))
        assertEquals(Market.GLUT, BotExchangeRules.market(10, 21))
    }

    @Test
    fun whatTheAskerTradesItselfCountsOnBothSides() {
        assertEquals(Market.BALANCED, BotExchangeRules.Demand(0, 10).market(10))
        assertEquals(Market.GLUT, BotExchangeRules.Demand(0, 11).market(10))
        assertEquals(Market.WANTED, BotExchangeRules.Demand(11, 0).market(10))
    }

    @Test
    fun aBalancedPriceStaysInABandAroundTheGuidePrice() {
        val balanced = BotExchangeRules.Demand(10, 10)

        assertEquals(1_100, balanced.bidLimit(1_000, 10))
        assertEquals(900, balanced.askLimit(1_000, 10))
        assertEquals(2_000, BotExchangeRules.Demand(100, 10).bidLimit(1_000, 10))
        assertEquals(2_000, BotExchangeRules.Demand(10, 100).bidLimit(1_000, 10))
        assertEquals(1, BotExchangeRules.Demand(100, 10).askLimit(1_000, 10))
        assertEquals(1, BotExchangeRules.Demand(10, 100).askLimit(1_000, 10))
    }

    @Test
    fun aBidStopsAtTwiceTheGuidePriceWhileNobodySellsAndAnAskHasNoBandWhileNobodyBuys() {
        assertEquals(2_000, BotExchangeRules.Demand(100, 0).bidLimit(1_000, 1))
        assertEquals(2_000, BotExchangeRules.Demand(0, 0).bidLimit(1_000, 1))
        assertEquals(1, BotExchangeRules.Demand(0, 0).askLimit(1_000, 1))
    }

    @Test
    fun aBalancedPriceLeansTowardsWhatTheItemUsuallyCostsByThePull() {
        val balanced = BotExchangeRules.Demand(10, 10)

        assertEquals(-2.0, balanced.shift(1_200, 1_000, 10, 2.0))
        assertEquals(2.0, balanced.shift(800, 1_000, 10, 2.0))
        assertEquals(0.0, BotExchangeRules.Demand(100, 0).shift(1_200, 1_000, 10, 2.0))
    }

    @Test
    fun aStepDownUndoesAStepUp() {
        val up = BotExchangeRules.raise(10_000, 5.0, 1.0, 3)

        assertEquals(11_576, up)
        assertEquals(10_000, BotExchangeRules.lower(up, 5.0, 1.0, 3))
    }

    @Test
    fun oneVisitGoesHalfAsMuchUpOrAThirdDownAtMost() {
        assertEquals(1_500, BotExchangeRules.raise(1_000, 7.0, 3.0, 6))
        assertEquals(670, BotExchangeRules.lower(1_000, 7.0, 3.0, 6))
    }

    @Test
    fun aSmallPriceStillMovesByACoinAndAHeldOneNotAtAll() {
        assertEquals(6, BotExchangeRules.raise(5, 3.0, 0.5, 1))
        assertEquals(4, BotExchangeRules.lower(5, 3.0, 0.5, 1))
        assertEquals(1, BotExchangeRules.lower(1, 3.0, 3.0, 6))
        assertEquals(5, BotExchangeRules.lower(5, 3.0, 0.0, 6))
        assertEquals(5, BotExchangeRules.raise(5, 3.0, 2.0, 0))
    }

    @Test
    fun aStepIsDueForEachWaitThatHasPassed() {
        assertEquals(0, BotExchangeRules.steps(59, 60, 6))
        assertEquals(1, BotExchangeRules.steps(60, 60, 6))
        assertEquals(6, BotExchangeRules.steps(6_000, 60, 6))
    }

    @Test
    fun theSafetyLimitAndTheShareOfTheCoins() {
        assertEquals(17, BotExchangeRules.floorOf(83, 5))
        assertEquals(415, BotExchangeRules.capOf(83, 5))
        assertEquals(25_000, BotExchangeRules.share(100_001, 0.25))
    }

    @Test
    fun anOfferIsTakenWhenItHasHalfOfWhatIsWanted() {
        val depth = ExchangeDepth(listOf(ExchangeDepth.Level(90, 4), ExchangeDepth.Level(95, 1)))

        assertEquals(95, BotExchangeRules.meetsSeller(depth, 80, 10))
        assertNull(BotExchangeRules.meetsSeller(depth, 95, 10))
        assertNull(BotExchangeRules.meetsSeller(depth, 80, 11))
        assertTrue(BotExchangeRules.meetsBuyer(depth, 96, 10) == 95)
        assertNull(BotExchangeRules.meetsBuyer(null, 96, 10))
    }
}
