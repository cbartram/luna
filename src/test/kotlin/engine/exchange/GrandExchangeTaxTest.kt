package engine.exchange

import engine.bot.coordinator.skill.ScriptFixtures
import engine.exchange.GrandExchange.PlaceResult
import engine.exchange.OfferType.BUY
import engine.exchange.OfferType.SELL
import io.luna.Luna
import io.luna.game.model.def.ItemExchangeDefinition
import io.luna.util.GsonUtils
import io.luna.util.parser.impl.ItemExchangeDefinitionFileParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

/**
 * Checks the sales tax of the Grand Exchange, with the shipped list of items.
 *
 * @author cbartram
 */
internal class GrandExchangeTaxTest {

    private val taxed = exchange("""{"tax_enabled": true}""")

    @Test
    fun theSellerGetsEveryCoinWithTheShippedSettings() {
        val shipped = GrandExchange(Luna.settings().exchange(), { 0L })
        assertNull(shipped.saleTax(WHIP, 1_000_000, 1))

        val trade = sell(shipped, WHIP, 10, 1_000_000)
        assertEquals(0L, trade.tax)
        assertEquals(10_000_000L, trade.sell.coins)
        assertEquals(10_000_000L, trade.sell.readyCoins)
    }

    @Test
    fun theTaxIsRoundedDownForEachItemAndCapped() {
        val expected = mapOf(
            1 to 0L, 49 to 0L, 50 to 1L, 99 to 1L, 100 to 2L, 249_999_999 to 4_999_999L,
            250_000_000 to 5_000_000L, 1_000_000_000 to 5_000_000L, Int.MAX_VALUE to 5_000_000L)
        for ((price, tax) in expected) {
            assertEquals(tax, taxed.saleTax(WHIP, price, 1), "price $price")
        }
        assertEquals(100L, taxed.saleTax(WHIP, 99, 100))
        assertEquals(5_000_000L * Int.MAX_VALUE, taxed.saleTax(WHIP, Int.MAX_VALUE, Int.MAX_VALUE))
    }

    @Test
    fun theSellerPaysTheTaxAndTheBuyerDoesNot() {
        // The whip can be bought only 70 times in 4 hours.
        val trade = sell(taxed, ANCHOVIES, 100, 99)

        assertEquals(100L, trade.tax)
        assertEquals(99, trade.price)
        assertEquals(9900L, trade.coins)
        assertEquals(9900L, trade.buy.coins)
        assertEquals(0L, trade.buy.tax)
        assertEquals(9800L, trade.sell.coins)
        assertEquals(9800L, trade.sell.readyCoins)
        assertEquals(100L, trade.sell.tax)
    }

    @Test
    fun theTaxIsTakenFromThePriceThatWasPaid() {
        taxed.place("buyer", BUY, WHIP, 1, 300_000_000)
        val placed = taxed.place("seller", SELL, WHIP, 1, 100) as PlaceResult.Placed

        assertEquals(295_000_000L, placed.offer.readyCoins)
        assertEquals(5_000_000L, placed.offer.tax)
    }

    @Test
    fun anExemptItemIsSoldWithoutTax() {
        assertEquals(0L, taxed.saleTax(LOBSTER, 1000, 5))
        val trade = sell(taxed, LOBSTER, 5, 1000)
        assertEquals(0L, trade.tax)
        assertEquals(5000L, trade.sell.readyCoins)
    }

    @Test
    fun anOfferFromBeforeTheTaxIsTaxedFromThenOnOnly() {
        val exchange = exchange("""{}""")
        exchange.place("seller", SELL, WHIP, 10, 100)
        exchange.place("buyer", BUY, WHIP, 4, 100)

        // As after a restart with the tax turned on.
        exchange.taxPercent = 2
        exchange.place("buyer", BUY, WHIP, 6, 100)

        val after = exchange.offersOf("seller").single()
        assertEquals(1000L - 12, after.readyCoins)
        assertEquals(1000L - 12, after.coins)
        assertEquals(12L, after.tax)
    }

    @Test
    fun thePercentIsASetting() {
        assertEquals(10L, exchange("""{"tax_enabled": true, "tax_percent": 10}""").saleTax(WHIP, 100, 1))
        assertNull(exchange("""{"tax_percent": 10}""").saleTax(WHIP, 100, 1))
        for (bad in intArrayOf(-1, 100)) {
            assertThrows(IllegalArgumentException::class.java) {
                exchange("""{"tax_enabled": true, "tax_percent": $bad}""")
            }
        }
    }

    private fun exchange(settings: String) =
        GrandExchange(GsonUtils.GSON.fromJson(settings, ExchangeSettings::class.java), { 0L })

    private fun sell(exchange: GrandExchange, item: Int, quantity: Int, price: Int): ExchangeTrade {
        val trades = mutableListOf<ExchangeTrade>()
        exchange.addUnsavedListener { if (it is ExchangeEvent.Traded) trades += it.trade }
        exchange.place("buyer", BUY, item, quantity, price)
        exchange.place("seller", SELL, item, quantity, price)
        return trades.single()
    }

    companion object {
        private const val WHIP = 4151
        private const val LOBSTER = 379
        private const val ANCHOVIES = 319

        @JvmStatic
        @BeforeAll
        fun load() {
            ScriptFixtures.initialize()
            if (ItemExchangeDefinition.ALL.getSize() == 0) {
                ItemExchangeDefinitionFileParser().run()
            }
        }
    }
}
