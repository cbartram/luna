package engine.exchange

import engine.exchange.OfferType.BUY
import engine.exchange.OfferType.SELL
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Checks what listeners of the Grand Exchange hear, also when they change it while they are being told.
 *
 * @author cbartram
 */
internal class GrandExchangeListenerTest {

    private val exchange = GrandExchange(8, 7, { 5L }, { true }, { null })

    @Test
    fun everyChangeIsToldInTheOrderItHappened() {
        val heard = record()
        exchange.place("a", SELL, 1, 1, 10)
        exchange.place("b", BUY, 1, 2, 10)
        exchange.abort("b", 2)
        exchange.collect("b", 2, 1, 10)
        exchange.loggedOut("a", 3)
        exchange.loggedIn("a")

        assertEquals(listOf("placed 1", "placed 2", "traded 2/1", "aborted 2", "collected 2", "away a 3",
            "away a null"), heard)
    }

    @Test
    fun aListenerCanChangeTheExchangeWithoutChangingTheOrder() {
        exchange.place("a", SELL, 1, 1, 10)
        exchange.place("b", SELL, 1, 1, 10)
        var filledWhenTold = 0
        var stateWhenTold: OfferState? = null
        var reacted = false
        exchange.addUnsavedListener { event ->
            if (event is ExchangeEvent.Traded && !reacted) {
                reacted = true
                // The buy offer has finished all its trades, although only the first one has been told.
                filledWhenTold = event.trade.buy.filled
                stateWhenTold = exchange.offer(3)?.state
                exchange.place("d", SELL, 1, 1, 10)
                exchange.collect("c", 3, 1, 0)
            }
        }
        val heard = record()

        exchange.place("c", BUY, 1, 2, 10)

        assertEquals(1, filledWhenTold)
        assertEquals(OfferState.FINISHED, stateWhenTold)
        assertEquals(listOf("placed 3", "traded 3/1", "traded 3/2", "placed 4", "collected 3"), heard)
    }

    @Test
    fun aListenerThatThrowsKeepsNothingFromTheOthers() {
        exchange.addUnsavedListener { throw IllegalStateException("Broken listener.") }
        val heard = record()
        exchange.place("a", SELL, 1, 1, 10)
        exchange.place("b", BUY, 1, 1, 10)

        assertEquals(listOf("placed 1", "placed 2", "traded 2/1"), heard)
    }

    @Test
    fun aListenerThatThrowsAnErrorIsHiddenFromTheCallerAndTheOthers() {
        exchange.addUnsavedListener { throw AssertionError("Broken listener.") }
        val heard = record()
        exchange.place("a", SELL, 1, 1, 10)
        val result = exchange.place("b", BUY, 1, 1, 10)
        exchange.place("a", SELL, 1, 1, 10)
        val aborted = exchange.abort("a", 3)
        val collected = exchange.collect("b", 2, 1, 0)

        assertTrue(result is GrandExchange.PlaceResult.Placed)
        assertTrue(aborted)
        assertTrue(collected)
        assertEquals(listOf("placed 1", "placed 2", "traded 2/1", "placed 3", "aborted 3", "collected 2"), heard)
    }

    private fun record(): List<String> {
        val heard = mutableListOf<String>()
        exchange.addUnsavedListener { event ->
            heard += when (event) {
                is ExchangeEvent.Placed -> "placed ${event.offer.id}"
                is ExchangeEvent.Traded -> "traded ${event.trade.buy.id}/${event.trade.sell.id}"
                is ExchangeEvent.Aborted -> "aborted ${event.offer.id}"
                is ExchangeEvent.Collected -> "collected ${event.offer.id}"
                is ExchangeEvent.LimitStarted -> "limit ${event.account} ${event.itemId}"
                is ExchangeEvent.LimitEnded -> "limit over ${event.account} ${event.itemId}"
                is ExchangeEvent.Away -> "away ${event.account} ${event.since}"
            }
        }
        return heard
    }
}
