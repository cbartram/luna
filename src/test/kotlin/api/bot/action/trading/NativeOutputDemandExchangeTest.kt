package api.bot.action.trading

import api.predef.*
import engine.exchange.ExchangeBid
import engine.exchange.Items.LOGS
import engine.exchange.OfferType
import io.luna.Luna
import io.luna.LunaSettings
import io.luna.game.model.mob.bot.Bot
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.Mockito.CALLS_REAL_METHODS
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockStatic
import org.mockito.Mockito.`when`

/**
 * The open buy offers of the exchange as demand that bots work for.
 *
 * @author cbartram
 */
internal class NativeOutputDemandExchangeTest : ExchangeOrderFixture() {

    private fun depth(bot: Bot) = NativeOutputDemand.depth(bot, LOGS).map { it.quantity to it.unitPrice }

    @Test
    fun offersOfPlayersAndBotsCount() = exchange {
        val alice = bot()
        val player = bot("player", merchant = false)
        `when`(player.isBot).thenReturn(false)
        buyOffer(4, 90, player)
        buyOffer(6, 80)

        assertEquals(listOf(4 to 90L, 10 to 80L), depth(alice))
        assertEquals(mapOf(LOGS to NativeOutputDemand.Bid(90, 10)), NativeOutputDemand.exchangeBids(alice))
        assertTrue(LOGS in NativeOutputDemand.candidateIds(alice))
    }

    @Test
    fun ownOffersDoNot() = exchange {
        val alice = bot()
        buyOffer(4, 90, alice)

        assertEquals(emptyList<Any>(), depth(alice))
        assertEquals(emptyMap<Int, Any>(), NativeOutputDemand.exchangeBids(alice))

        buyOffer(3, 70)
        nextTick(tick = 1)
        assertEquals(listOf(3 to 70L), depth(alice))
        assertEquals(70, NativeOutputDemand.exchangeBids(alice)[LOGS]?.price)
    }

    @Test
    fun pausedOffersDoNotCount() = exchange {
        val alice = bot()
        val owner = buyOffer(4, 90)
        server.logout(owner.username)
        server.settle()
        assertEquals(listOf(4 to 90L), depth(alice))

        server.now += 8L * 24 * 60 * 60 * 1_000
        nextTick(tick = 1)
        assertEquals(emptyList<Any>(), depth(alice))
        assertEquals(emptyMap<Int, ExchangeBid>(), server.service.bids())
    }

    @Test
    fun aClosedExchangeCountsForNothing() = exchange {
        val alice = bot()
        buyOffer(4, 90)
        server.service.isEnabled = false

        assertEquals(emptyList<Any>(), depth(alice))
        assertEquals(emptyMap<Int, Any>(), NativeOutputDemand.exchangeBids(alice))
        assertNull(NativeOutputDemand.orders(alice, LOGS))
    }

    @Test
    fun aShareOfZeroCountsForNothing() = exchange {
        val alice = bot()
        buyOffer(4, 90)
        val settings = mock(LunaSettings::class.java, RETURNS_DEEP_STUBS)
        `when`(settings.exchange().botShare()).thenReturn(0.0)

        mockStatic(Luna::class.java, CALLS_REAL_METHODS).use { luna ->
            luna.`when`<LunaSettings> { Luna.settings() }.thenReturn(settings)
            assertEquals(emptyList<Any>(), depth(alice))
            assertEquals(emptyMap<Int, Any>(), NativeOutputDemand.exchangeBids(alice))
        }
    }

    @Test
    fun aBotThatTakesNoPartSeesNone() = exchange {
        val idle = bot("idle", merchant = false)
        buyOffer(4, 90)

        assertEquals(emptyList<Any>(), depth(idle))
        BotExchangeOrders.noteCoins(idle, true)
        assertEquals(listOf(4 to 90L), depth(idle))
    }

    @Test
    fun offersUnderHalfOfTheGuidePriceDoNotCount() = exchange {
        val alice = bot()
        buyOffer(4, 49)
        assertEquals(emptyList<Any>(), depth(alice))
        assertEquals(emptyMap<Int, Any>(), NativeOutputDemand.exchangeBids(alice))

        buyOffer(2, 50)
        nextTick(tick = 1)
        assertEquals(listOf(2 to 50L), depth(alice))
    }

    @Test
    fun theListIsWorkedOutOnceATick() = exchange {
        val alice = bot()
        buyOffer(4, 90)
        assertEquals(90, NativeOutputDemand.exchangeBids(alice)[LOGS]?.price)

        buyOffer(4, 95)
        assertEquals(90, NativeOutputDemand.exchangeBids(alice)[LOGS]?.price)
        nextTick(tick = 1)
        assertEquals(95, NativeOutputDemand.exchangeBids(alice)[LOGS]?.price)
    }

    @Test
    fun bidsNameTheBestPriceOfAnotherAccount() = exchange {
        val alice = bot()
        val owner = buyOffer(1, 90)
        buyOffer(1, 85, owner)
        buyOffer(1, 60)
        offer(OfferType.SELL, LOGS, 1, 200)

        assertEquals(ExchangeBid(LOGS, 90, owner.username, 60, 3), server.service.bids()[LOGS])
        assertEquals(90, NativeOutputDemand.exchangeBids(alice)[LOGS]?.price)
    }
}
