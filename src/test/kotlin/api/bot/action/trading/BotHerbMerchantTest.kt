package api.bot.action.trading

import api.bot.action.trading.BotMerchantSpecialty.*
import api.bot.script.InventoryProductionFixtures
import api.predef.world
import io.luna.game.model.def.WantedItemDefinition
import io.luna.game.model.def.ItemEconomyDefinition
import io.luna.game.model.def.NotedItem
import io.luna.game.model.item.Item
import io.luna.game.model.item.economy.WorldEconomy
import io.luna.util.parser.impl.ItemEconomyDefinitionFileParser
import io.luna.util.parser.impl.WantedItemDefinitionFileParser
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.*
import kotlin.random.Random

/**
 * Verifies which accounts trade herbs, what they accept, and that they offer again what they collected.
 *
 * @author cbartram
 */
class BotHerbMerchantTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun fixtures() {
            InventoryProductionFixtures.initializeCombat()
            if (WantedItemDefinition.DEFAULT.size == 0) WantedItemDefinitionFileParser().run()
            if (ItemEconomyDefinition.ALL.size == 0) ItemEconomyDefinitionFileParser().run()
        }
    }

    /**
     * The ranges without herb and food merchants. Their 24 to 39 come from the end of the general ones.
     */
    private fun withoutHerbs(roll: Int): BotMerchantSpecialty = when (roll) {
        in 0..39 -> GENERAL
        in 40..54 -> RUNES
        in 55..69 -> EQUIPMENT
        in 70..84 -> SKILLING
        in 85..87 -> ORES
        in 88..90 -> BARS
        in 91..93 -> SEEDS
        in 94..96 -> LOGS
        else -> RAW_FISH
    }

    @Test
    fun herbMerchantsOnlyComeFromTheirShareOfTheGeneralOnes() {
        var herbs = 0
        for (number in 0 until 5_000) {
            val name = "account$number"
            val roll = Math.floorMod(name.hashCode(), 100)
            val expected = when (roll) {
                in 24..31 -> FOOD
                in 32..39 -> HERBS
                else -> withoutHerbs(roll)
            }
            assertEquals(expected, BotMerchantSpecialty.forAccount(name), "roll=$roll")
            if (expected == HERBS) herbs++
        }
        assertTrue(herbs in 300..500, "herb merchants=$herbs")
        assertEquals(GENERAL, BotMerchantSpecialty.forAccount(""))
    }

    @Test
    fun herbMerchantsAcceptEveryFormOfHerbloreStockAndNothingElse() {
        assertTrue(HerbloreStock.ids.filter { Item(it).itemDef.isTradeable }.all(HERBS::accepts))
        for (id in listOf(1511, 556, 436, 317, 227, 592, 139, 5318)) assertFalse(HERBS.accepts(id), "item=$id")
        assertTrue(HERBS.catalogue.all(HERBS::accepts))
    }

    @Test
    fun otherSpecialtiesAcceptHerbsAsBefore() {
        for (id in listOf(207, 231, 99)) {
            assertEquals(listOf(GENERAL, SKILLING, HERBS), BotMerchantSpecialty.entries.filter { it.accepts(id) })
        }
        assertEquals(listOf(GENERAL, SKILLING, SEEDS, HERBS), BotMerchantSpecialty.entries.filter { it.accepts(5295) })
        assertEquals(listOf(GENERAL, SKILLING, LOGS), BotMerchantSpecialty.entries.filter { it.accepts(1511) })
    }

    @Test
    fun collectedHerbsLeadTheBatchWithoutAnySamples() {
        val bot = InventoryProductionFixtures.bot()
        `when`(bot.username).thenReturn("herbs")
        val popular = listOf(1511, 1521, 1519, 436, 438, 440, 442, 444)
        val stock = (popular + listOf(207, 231)).map { BotTradeItem(Item(it, 200), 25, BotTradePurpose.MERCHANT_SELL, bot) }
        fun batch(collects: (Int) -> Boolean) = BotTradeSelection.merchantSales(stock, Random(1), collects = collects) {
            if (it in popular) 1_000L else 0L
        }.map { it.item.id }

        assertEquals(setOf(207, 231), batch { it in HerbloreStock }.take(2).toSet())
        assertTrue(batch { false }.none { it in HerbloreStock })
    }

    @Test
    fun herbMerchantsBuyBelowTheGuidePriceAndResellAboveIt() {
        val fixtureWorld = world
        val originalEconomy = fixtureWorld.economy
        val economy = mock(WorldEconomy::class.java)
        `when`(economy.getPrice(anyInt())).thenReturn(100L)
        `when`(economy.getRealPrice(anyInt())).thenReturn(100.0)
        `when`(fixtureWorld.economy).thenReturn(economy)
        val notes = listOf(207, 231, 1511).map(::NotedItem)
        try {
            val names = (0..2_000).map { "merchant$it" }
            fun merchant(specialty: BotMerchantSpecialty) = InventoryProductionFixtures.bot().also { bot ->
                `when`(bot.username).thenReturn(names.first { BotMerchantSpecialty.forAccount(it) == specialty })
                `when`(bot.preferences.isMerchant).thenReturn(true)
                `when`(bot.preferences.isSkiller).thenReturn(true)
            }
            val coins = listOf(BotTradeItem(Item(995, 100_000), 1, BotTradePurpose.MERCHANT_BUY, merchant(HERBS)))
            fun wanted(specialty: BotMerchantSpecialty) = BotTradeManager.computeExpected(merchant(specialty),
                BotTradePrice.EXACT, BotTradePurpose.MERCHANT_BUY, coins).associate { it.item.id to it.price }

            val herbs = wanted(HERBS)
            assertTrue(herbs.keys.containsAll(HERBS.catalogue), "missing=${HERBS.catalogue - herbs.keys}")
            for (id in HERBS.catalogue) assertTrue(herbs.getValue(id) < guide(id), "item=$id price=${herbs[id]}")
            assertTrue(wanted(RUNES).keys.none { it in HerbloreStock })

            val stocked = merchant(HERBS)
            InventoryProductionFixtures.bank(stocked, Item(207, 5), Item(231, 5), Item(1511, 5))
            val sales = BotTradeManager.computeOfferItems(stocked, BotTradePrice.EXACT, BotTradePurpose.MERCHANT_SELL,
                nativeTrade = true, routineSale = true).associateBy { it.item.id }
            assertEquals(setOf(207, 231), sales.keys)
            for (sale in sales.values) {
                assertEquals(5, sale.item.amount, "A brewer can use the whole lot.")
                assertTrue(sale.price > 100, "price=${sale.price}")
            }
        } finally {
            notes.forEach(NotedItem::close)
            `when`(fixtureWorld.economy).thenReturn(originalEconomy)
        }
    }

    private fun guide(id: Int): Long = BotMerchantValuation.peekGuide(id)
}
