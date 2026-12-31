package engine.coins

import engine.exchange.ExchangeOffer
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.bot.Bot
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

/**
 * Tests the counting of the coins that the offers of the Grand Exchange hold, and of players against bots.
 *
 * @author cbartram
 */
class CoinLedgerTest {

    private val ledger = CoinLedger()

    private fun bot(name: String) = mock(Bot::class.java).also { `when`(it.username).thenReturn(name) }

    private fun person(name: String) = mock(Player::class.java).also { `when`(it.username).thenReturn(name) }

    private fun CoinFlows.of(flows: Map<CoinSource, CoinFlow>) = flows.mapValues { it.value.made to it.value.removed }

    @Test
    fun `coins that an offer holds are not removed`() {
        val buyer = bot("buyer")
        ledger.observed(buyer, -1_000)
        assertTrue(ledger.drain(mapOf("buyer" to 1_000L)) { true }.bots.isEmpty())

        // Collected again.
        ledger.observed(buyer, 1_000)
        assertTrue(ledger.drain(emptyMap()) { true }.bots.isEmpty())
    }

    @Test
    fun `a fill moves coins and only the tax is removed`() {
        ledger.startingWith(mapOf("buyer" to 1_000L))
        ledger.filled("buyer", true, "seller", true, 1_000, 10)
        val flows = ledger.drain(mapOf("seller" to 990L)) { true }
        assertEquals(mapOf(CoinSource.TAX to (0L to 10L)), flows.of(flows.bots))
    }

    @Test
    fun `offers that were there at the start count for nothing`() {
        ledger.startingWith(mapOf("away" to 5_000L))
        val flows = ledger.drain(mapOf("away" to 5_000L)) { true }
        assertTrue(flows.bots.isEmpty())
        assertTrue(flows.players.isEmpty())
    }

    @Test
    fun `players are counted apart from bots`() {
        ledger.made(person("christian"), CoinSource.ALCHEMY, 7)
        ledger.observed(person("christian"), 7)
        ledger.made(bot("Bot1"), CoinSource.ALCHEMY, 9)
        ledger.observed(bot("Bot1"), 9)
        val flows = ledger.drain(emptyMap()) { true }
        assertEquals(mapOf(CoinSource.ALCHEMY to (9L to 0L)), flows.of(flows.bots))
        assertEquals(mapOf(CoinSource.ALCHEMY to (7L to 0L)), flows.of(flows.players))
    }

    @Test
    fun `what was taken is not taken again`() {
        ledger.observed(bot("Bot1"), 5)
        ledger.drain(emptyMap()) { true }
        assertTrue(ledger.drain(emptyMap()) { true }.bots.isEmpty())
    }

    @Test
    fun `offers add up what they hold and what waits`() {
        val offer = mock(ExchangeOffer::class.java)
        `when`(offer.account).thenReturn("a")
        `when`(offer.heldCoins).thenReturn(10)
        `when`(offer.readyCoins).thenReturn(5)
        assertEquals(mapOf("a" to 30L), offerCoins(listOf(offer, offer)))
    }
}
