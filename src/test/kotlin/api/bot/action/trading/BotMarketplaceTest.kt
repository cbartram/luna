package api.bot.action.trading

import api.bot.script.InventoryProductionFixtures
import api.bot.webwalk.TestCache
import api.bot.zone.SubZone
import api.predef.world
import engine.spawn.NewerMap
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`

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

    /** Traders stand on every second tile of both axes, and those who only pass need space between them. */
    @Test
    fun theSquareHasMoreTilesThanTraders() {
        TestCache.require377()
        InventoryProductionFixtures.initialize()
        val collision = NewerMap(setOf(49 to 54)).world.collisionManager
        val before = world.collisionManager
        `when`(world.collisionManager).thenReturn(collision)
        try {
            val spots = BotMarketplace.VARROCK.positions.count { it.x % 2 == 0 && it.y % 2 == 0 }
            assertTrue(spots >= BotMarketplace.VARROCK.tradingCapacity) { "only $spots tiles" }
        } finally {
            `when`(world.collisionManager).thenReturn(before)
        }
    }
}
