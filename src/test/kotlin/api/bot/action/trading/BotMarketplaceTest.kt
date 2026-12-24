package api.bot.action.trading

import api.bot.zone.SubZone
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Checks where the marketplaces of bots are.
 *
 * @author cbartram
 */
class BotMarketplaceTest {

    @Test
    fun botsArriveInsideTheMarketTheyTradeAt() {
        for (market in BotMarketplace.entries) {
            assertTrue(market.contains(market.arrival)) { "$market does not contain its arrival ${market.arrival}" }
            assertEquals(market, BotMarketplace.forZone(market.activityZone))
        }
    }

    @Test
    fun varrockTradersStandInTheGrandExchange() {
        val tiles = BotMarketplace.VARROCK.anchors.flatMap { it.computePositions() }
        assertTrue(tiles.all { it in SubZone.GRAND_EXCHANGE.area && it in BotMarketplace.VARROCK.activityZone.area })
        assertTrue(tiles.none { it in SubZone.HOME.area })
    }
}
