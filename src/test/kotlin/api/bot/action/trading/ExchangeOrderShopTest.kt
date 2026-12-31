package api.bot.action.trading

import engine.exchange.Items.LOGS
import io.luna.game.model.item.shop.Shop
import io.luna.game.model.mob.bot.Bot
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.anyInt
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockingDetails
import org.mockito.Mockito.`when`
import java.util.OptionalInt

/**
 * Buying in a shop for a buy offer of the exchange.
 *
 * @author cbartram
 */
internal class ExchangeOrderShopTest : ExchangeOrderFixture() {

    private fun shop(unit: Int): Shop {
        val shop = mock(Shop::class.java, RETURNS_DEEP_STUBS)
        `when`(shop.computeBuyValue(anyInt(), anyInt())).thenAnswer {
            OptionalInt.of(unit * it.getArgument<Int>(1))
        }
        return shop
    }

    /** What the bot would buy to resell, with buyers who take it at 200. */
    private fun quote(bot: Bot, unit: Int): NativeShopOpportunities.Deal? {
        val method = NativeShopOpportunities::class.java.declaredMethods.single { it.name == "quote" }
        method.isAccessible = true
        val shop = shop(unit)
        val stock = NativeShopOpportunities::class.java.declaredMethods.single { it.name == "stock" }
        stock.isAccessible = true
        `when`(shop.items.computeIndexForId(LOGS)).thenReturn(0)
        `when`(shop.items[0]!!.isDynamic).thenReturn(false)
        `when`(shop.originalStock(0)).thenReturn(100)
        `when`(shop.items.computeAmountForIndex(0)).thenReturn(100)
        return method.invoke(NativeShopOpportunities, bot, shop, LOGS, LOGS, 10, 100_000,
            BotMerchantCapital.snapshot(bot), listOf(NativeOutputDemand.Depth(10, 200)),
            System.currentTimeMillis() + 60_000L, 40.0, "") as NativeShopOpportunities.Deal?
    }

    private fun seller(): Bot = bot("seller", true, io.luna.game.model.item.Item(995, 100_000))

    @Test
    fun coinsDoNotGoIntoStockThatOnlyAnOfferWouldPayFor() = exchange {
        val alice = seller()
        buyOffer(10, 200)
        assertNotNull(quote(alice, 50))
        assertNull(quote(alice, 120), "Over the guide price of 100 with the margin.")

        server.service.isEnabled = false
        assertNotNull(quote(alice, 120), "As before with a closed exchange.")
    }

    @Test
    fun stockForAnOfferIsTakenOnAndSoldToIt() = exchange {
        val alice = seller()
        buyOffer(10, 200)
        val deal = checkNotNull(quote(alice, 50)).copy(identity = java.util.UUID.randomUUID().toString())

        assertTrue(NativeShopOpportunities.reserve(alice, deal))

        assertNotNull(BotExchangeOrders.work(alice, LOGS))
        assertTrue(mockingDetails(alice).invocations.any { it.method.name == "log" &&
            it.arguments[0].toString().startsWith("Exchange order: starting work") })
    }
}
