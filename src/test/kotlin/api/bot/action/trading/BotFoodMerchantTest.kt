package api.bot.action.trading

import api.bot.action.trading.BotMerchantSpecialty.*
import api.bot.script.InventoryProductionFixtures
import io.luna.game.model.def.WantedItemDefinition
import io.luna.util.parser.impl.WantedItemDefinitionFileParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`

/**
 * Checks which accounts trade cooked food and what they take.
 *
 * @author cbartram
 */
class BotFoodMerchantTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun fixtures() {
            InventoryProductionFixtures.initializeCombat()
            if (WantedItemDefinition.DEFAULT.size == 0) WantedItemDefinitionFileParser().run()
        }
    }

    /**
     * The types before there were food merchants.
     */
    private fun before(roll: Int): BotMerchantSpecialty = when (roll) {
        in 0..31 -> GENERAL
        in 32..39 -> HERBS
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
    fun onlyTheEndOfTheGeneralOnesBecomesFoodMerchants() {
        var food = 0
        for (number in 0 until 5_000) {
            val name = "account$number"
            val roll = Math.floorMod(name.hashCode(), 100)
            val expected = if (roll in 24..31) FOOD else before(roll)
            assertEquals(expected, BotMerchantSpecialty.forAccount(name), "roll=$roll")
            if (expected == FOOD) food++
        }
        assertTrue(food in 300..500, "food merchants=$food")
    }

    @Test
    fun foodMerchantsTakeCookedFishAndNoRaresOrRawFish() {
        assertTrue(FOOD.catalogue.all(FOOD::accepts))
        for (id in listOf(361, 379, 373, 385, 7946)) assertTrue(FOOD.accepts(id), "item=$id")
        // Raw fish, shrimps, wine, an Easter egg, a pumpkin and a potion.
        for (id in listOf(359, 377, 371, 383, 315, 1993, 1961, 1959, 139)) assertFalse(FOOD.accepts(id), "item=$id")
        assertEquals(listOf(GENERAL, FOOD), BotMerchantSpecialty.entries.filter { it.accepts(379) })
        assertEquals(listOf(GENERAL, SKILLING, RAW_FISH), BotMerchantSpecialty.entries.filter { it.accepts(377) })
    }

    @Test
    fun foodAndHerbMerchantsOfferWhatTheyCollected() {
        fun merchant(type: BotMerchantSpecialty) = InventoryProductionFixtures.bot().also { bot ->
            `when`(bot.username).thenReturn((0..9_999).map { "merchant$it" }
                .first { BotMerchantSpecialty.forAccount(it) == type })
        }
        assertTrue(BotMerchantSpecialty.collects(merchant(FOOD), 379))
        assertFalse(BotMerchantSpecialty.collects(merchant(FOOD), 207))
        assertTrue(BotMerchantSpecialty.collects(merchant(HERBS), 207))
        assertFalse(BotMerchantSpecialty.collects(merchant(GENERAL), 379))
    }
}
