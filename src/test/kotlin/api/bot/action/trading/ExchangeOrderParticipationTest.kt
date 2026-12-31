package api.bot.action.trading

import api.predef.*
import engine.bot.coordinator.GoldAcquisitionCoordinator
import engine.exchange.Items.LOGS
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mockingDetails
import org.mockito.Mockito.`when`

/**
 * Which bots work for the buy offers of the exchange.
 *
 * @author cbartram
 */
internal class ExchangeOrderParticipationTest : ExchangeOrderFixture() {

    @Test
    fun aBotThatSeeksProfitTakesPart() = exchange {
        assertTrue(NativeOutputDemand.takesPart(bot()))
        assertFalse(NativeOutputDemand.takesPart(bot("idle", merchant = false)))
    }

    @Test
    fun aBotThatNeedsCoinsTakesPartFromWhenItIsAsked() = exchange {
        val poor = bot("poor", merchant = false)
        `when`(poor.preferences.isSkiller).thenReturn(true)
        assertFalse(NativeOutputDemand.takesPart(poor))

        assertTrue(GoldAcquisitionCoordinator.needsCoins(poor))

        assertTrue(NativeOutputDemand.takesPart(poor))
    }

    @Test
    fun askingAboutCoinsChangesNothingWhileTheExchangeIsClosed() = exchange {
        val poor = bot("poor", merchant = false)
        `when`(poor.preferences.isSkiller).thenReturn(true)
        server.service.isEnabled = false

        assertTrue(GoldAcquisitionCoordinator.needsCoins(poor))
        server.service.isEnabled = true

        assertFalse(BotExchangeOrders.shortOfCoins(poor))
    }

    @Test
    fun aBotThatTakesNoPartSeesTheSameAsWithAClosedExchange() = exchange {
        val idle = bot("idle", merchant = false)
        buyOffer(10, 90)
        val hand = NativeOutputDemand.candidateIds(idle.world)

        assertEquals(hand, NativeOutputDemand.candidateIds(idle))
        assertEquals(emptyList<Any>(), NativeOutputDemand.depth(idle, LOGS))
        assertFalse(NativeOutputDemand.reserve(idle, identity("idle"), mapOf(LOGS to 1L),
            System.currentTimeMillis() + 60_000L))
        assertTrue(mockingDetails(idle).invocations.none { it.method.name == "log" })
    }
}
