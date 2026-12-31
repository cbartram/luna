package api.bot.action.trading

import api.predef.world
import com.google.common.collect.ImmutableSet
import io.luna.game.model.def.WantedItemDefinition
import org.mockito.Mockito.mockingDetails
import org.mockito.Mockito.`when`
import org.junit.jupiter.api.Assertions.assertNotNull
import io.luna.game.model.item.Item
import game.bot.scripts.trading.TradeBotScript
import api.bot.script.InventoryProductionFixtures
import engine.exchange.ExchangeResult
import engine.exchange.Items.LOGS
import io.luna.game.model.mob.bot.Bot
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * One buy offer of the exchange and the bots that commit to work for it.
 *
 * @author cbartram
 */
internal class NativeOutputDemandLeaseTest : ExchangeOrderFixture() {

    private val later get() = System.currentTimeMillis() + 60_000L

    private fun reserve(bot: Bot, identity: String, quantity: Long) =
        NativeOutputDemand.reserve(bot, identity, mapOf(LOGS to quantity), later)

    private fun left(bot: Bot) = NativeOutputDemand.depth(bot, LOGS).firstOrNull()?.quantity ?: 0

    @Test
    fun aSecondBotGetsNothingOfATakenOrder() = exchange {
        val alice = bot()
        val carol = bot("carol")
        buyOffer(10, 90)
        val first = identity("first")

        assertTrue(reserve(alice, first, 10))
        assertFalse(reserve(carol, identity("second"), 1))
        assertEquals(NativeOutputDemand.Order(LOGS, 10, 90), BotExchangeOrders.work(alice, LOGS))
        NativeOutputDemand.release(first)
        assertEquals(NativeOutputDemand.Order(LOGS, 10, 90), BotExchangeOrders.work(alice, LOGS),
            "The work goes on without the commitment.")
    }

    @Test
    fun aRaisedOrderKeepsTheCommitment() = exchange {
        val alice = bot()
        val carol = bot("carol")
        val owner = buyOffer(10, 90)
        assertTrue(reserve(alice, identity("first"), 6))

        val session = server.service.open(owner)
        assertTrue(session.abort(0) is ExchangeResult.Aborted)
        session.close()
        server.settle()
        buyOffer(10, 95, owner)
        assertEquals(4, left(carol))
    }

    @Test
    fun aPartFillLeavesLessForOthers() = exchange {
        val alice = bot()
        val carol = bot("carol")
        buyOffer(10, 90)
        assertTrue(reserve(alice, identity("first"), 6))

        offer(engine.exchange.OfferType.SELL, LOGS, 5, 90)
        assertEquals(0, left(carol))
        assertFalse(reserve(carol, identity("second"), 1))
    }

    @Test
    fun releaseAndExpiryGiveItBack() = exchange {
        val alice = bot()
        val carol = bot("carol")
        buyOffer(10, 90)
        val first = identity("first")

        assertTrue(reserve(alice, first, 10))
        NativeOutputDemand.release(first)
        assertEquals(10, left(carol))

        val second = identity("second")
        val deadline = later
        assertTrue(NativeOutputDemand.reserve(alice, second, mapOf(LOGS to 10L), deadline))
        NativeOutputDemand.expire(deadline + BotExchangeOrders.SALE_MILLIS + 1)
        assertEquals(10, left(carol))
    }

    /** A bot on a trading spot who asks for logs by hand. */
    private fun handBuyer(market: BotMarketplace): TradeBotScript {
        val buyer = bot("hand", merchant = false)
        `when`(buyer.position).thenReturn(market.arrival)
        `when`(buyer.preferences.getWantedItem(LOGS)).thenReturn(WantedItemDefinition(LOGS, 1_000, 1, -1, -1,
            WantedItemDefinition.WantedItemPriority.HIGH, ImmutableSet.of()))
        InventoryProductionFixtures.inventory(buyer, Item(995, 1_000))
        val script = InventoryProductionFixtures.active(TradeBotScript(buyer, BotTradePurpose.BUY, market,
            purchaseTarget = Item(LOGS, 5), purchasePrice = 40,
            purchaseDeadline = System.currentTimeMillis() + 600_000L, asking = true))
        `when`(buyer.scriptStack.current()).thenReturn(script)
        set(script, "prepared", true)
        set(script, "carriedOffer", mapOf(995 to 1_000))
        set(script, "expected", listOf(BotTradeItem(Item(LOGS, 5), 40, BotTradePurpose.BUY, buyer)))
        assertNotNull(market.reserveTradingSpot(script))
        return script
    }

    private fun set(script: TradeBotScript, name: String, value: Any) =
        TradeBotScript::class.java.getDeclaredField(name).apply { isAccessible = true }.set(script, value)

    @Test
    fun aClosedExchangeSharesAHandOrderAsBefore() = exchange {
        val alice = bot()
        val carol = bot("carol")
        buyOffer(10, 90)
        val script = handBuyer(BotMarketplace.VARROCK)
        server.service.isEnabled = false
        try {
            assertEquals(listOf(NativeOutputDemand.Depth(1, 40)), NativeOutputDemand.depth(alice, LOGS))
            assertTrue(reserve(alice, identity("first"), 1))
            assertFalse(reserve(carol, identity("second"), 1))
            assertEquals(0, left(carol))
        } finally {
            BotMarketplace.VARROCK.releaseTradingSpot(script)
        }
        assertTrue(mockingDetails(alice).invocations.none { it.method.name == "log" })
    }

    @Test
    fun promisesAtTheDesksLeaveTheHandDemandOfOtherBotsAlone() = exchange {
        val alice = bot()
        val idle = bot("idle", merchant = false)
        val script = handBuyer(BotMarketplace.VARROCK)
        try {
            val before = NativeOutputDemand.depth(idle, LOGS)
            buyOffer(500, 90)
            assertTrue(reserve(alice, identity("desk"), 500))

            assertEquals(before, NativeOutputDemand.depth(idle, LOGS))
            assertEquals(listOf(NativeOutputDemand.Depth(1, 40)), before)
        } finally {
            BotMarketplace.VARROCK.releaseTradingSpot(script)
        }
    }

    @Test
    fun aBuyerWhoAsksByHandAndAtTheDesksCountsOnce() = exchange {
        val alice = bot()
        val script = handBuyer(BotMarketplace.VARROCK)
        try {
            buyOffer(3, 90, script.bot)

            assertEquals(3, NativeOutputDemand.depth(alice, LOGS).maxOf { it.quantity })
        } finally {
            BotMarketplace.VARROCK.releaseTradingSpot(script)
        }
    }

    @Test
    fun aSmallOfferDoesNotStopWorkThatHandBuyersPayFor() = exchange {
        val alice = bot()
        val script = handBuyer(LOGS, 40, 200)
        try {
            `when`(world.economy.peekPrice(LOGS)).thenReturn(20L)
            fun quote() = ProfitGatheringDemand.quote(alice, LOGS, unitCost = 30.0, marketOnly = true)
            val before = quote()
            assertNotNull(before)

            buyOffer(1, 50)
            // A new bot of the test sets the guide price of all items again.
            `when`(world.economy.peekPrice(LOGS)).thenReturn(20L)

            assertEquals(before?.quantity, quote()?.quantity)
        } finally {
            BotMarketplace.VARROCK.releaseTradingSpot(script)
        }
    }
}
