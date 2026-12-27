package game.skill.herblore

import engine.bot.coordinator.skill.ScriptFixtures
import game.player.item.consume.potion.PotionFamily
import game.skill.farming.herb.HerbSeed
import game.skill.herblore.grindIngredient.Ingredient
import game.skill.herblore.identifyHerb.Herb
import game.skill.herblore.makePotion.FinishedPotion
import game.skill.herblore.makeUnfPotion.UnfPotion
import io.luna.game.model.def.ItemEconomyDefinition
import io.luna.util.parser.impl.ItemEconomyDefinitionFileParser
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

/**
 * Checks that the seed prices make brewing pay, and that nothing earns coins by changing bottles.
 *
 * @author cbartram
 */
class HerblorePricesTest {

    companion object {
        private const val VIAL = 229
        private const val SHARK = 385

        /**
         * The least a potion is worth, as a multiple of everything that goes into it.
         */
        private const val MARGIN = 1.15

        // The fields below read enums that need item names, so the fixtures come first.
        init {
            ScriptFixtures.initialize()
        }

        /**
         * Potions without a price for their ingredients: they start from coconut milk, which bots do not make.
         */
        private val NOT_MADE_BY_BOTS = setOf(FinishedPotion.ANTIDOTE_PLUS, FinishedPotion.ANTIDOTE_PLUS_PLUS,
            FinishedPotion.WEAPON_POISON_EXTRA_STRONG, FinishedPotion.WEAPON_POISON_SUPER_STRONG)

        /**
         * Potions made for a quest. Blamish oil and its snail slime are untradeable, and so are the jungle herbs of
         * Relicym's balm, so none of these ingredients has a price.
         */
        private val UNTRADEABLE = setOf(FinishedPotion.BLAMISH_OIL, FinishedPotion.RELICYMS_BALM)

        /**
         * The jungle herbs of a quest. They are untradeable and only go into a potion of another quest.
         */
        private val JUNGLE_HERBS = setOf(Herb.SNAKE_WEED, Herb.ARDRIGAL, Herb.SITO_FOIL, Herb.VOLENCIA_MOSS,
            Herb.ROGUES_PURSE)

        private val herbs = Herb.entries - JUNGLE_HERBS

        @JvmStatic
        @BeforeAll
        fun fixtures() {
            if (ItemEconomyDefinition.ALL.size == 0) ItemEconomyDefinitionFileParser().run()
        }
    }

    private fun price(id: Int): Int = ItemEconomyDefinition.ALL.get(id).orElseThrow { AssertionError("no seed for $id") }
        .initialPrice

    @Test
    fun everyPotionIsWorthMoreThanItsIngredients() {
        val losing = (FinishedPotion.entries - NOT_MADE_BY_BOTS - UNTRADEABLE).mapNotNull { potion ->
            val base = if (potion == FinishedPotion.SERUM_207_ASHES_FIRST) UnfPotion.ASHES_VIAL.herb
                else UnfPotion.entries.first { it.id == potion.unf }.herb
            val cost = price(base) + price(UnfPotion.VIAL_OF_WATER) + price(potion.secondary)
            if (price(potion.id) >= cost * MARGIN) null else "$potion: ${price(potion.id)} for $cost"
        }
        assertEquals(emptyList<String>(), losing)
    }

    @Test
    fun unfinishedPotionsCoverTheirHerbAndWaterAndStillLeaveAMargin() {
        for (potion in UnfPotion.entries - UnfPotion.ASHES_VIAL - UnfPotion.ROGUES_PURSE) {
            assertTrue(price(potion.id) >= price(potion.herb) + price(UnfPotion.VIAL_OF_WATER), "$potion")
        }
        for (potion in FinishedPotion.entries - NOT_MADE_BY_BOTS - UNTRADEABLE - FinishedPotion.SERUM_207_ASHES_FIRST) {
            assertTrue(price(potion.id) >= (price(potion.unf) + price(potion.secondary)) * MARGIN, "$potion")
        }
    }

    @Test
    fun herbsAndTheirSeedsRiseWithTheirLevelAndRanarrStandsOut() {
        val ordinary = (herbs - Herb.RANARR_WEED).sortedBy { it.level }
        assertEquals(ordinary, ordinary.sortedBy { price(it.identified) })
        assertEquals(ordinary, ordinary.sortedBy { price(it.id) })
        for (herb in herbs) assertTrue(price(herb.id) <= price(herb.identified), "$herb")
        assertTrue(price(Herb.RANARR_WEED.identified) > 2 * price(Herb.TOADFLAX.identified))
        assertTrue(price(Herb.RANARR_WEED.id) > 2 * price(Herb.TOADFLAX.id))

        val seeds = (HerbSeed.entries - HerbSeed.RANARR).sortedBy { it.level }
        assertEquals(seeds, seeds.sortedBy { price(it.seedId) })
        assertTrue(price(HerbSeed.RANARR.seedId) > 2 * price(HerbSeed.TOADFLAX.seedId))
    }

    @Test
    fun grindingNeverLosesMoney() {
        for (ingredient in Ingredient.entries) {
            assertTrue(price(ingredient.newId) >= price(ingredient.id), "$ingredient")
        }
    }

    @Test
    fun decantingIsNoMoneyMachine() {
        val brewed = FinishedPotion.entries.map { it.id }.toSet()
        for (family in PotionFamily.ALL.filter { it.threeDose in brewed }) {
            // Three full bottles hold what four bottles of three doses did, and leave one vial.
            val before = 4.0 * price(family.threeDose)
            val after = 3.0 * price(family.fourDose) + price(VIAL)
            assertEquals(1.0, after / before, 0.03, "${family.potion}")
            // Splitting a full bottle takes three more vials.
            val singles = 4.0 * price(family.ids.single { family.doses(it) == 1 })
            assertTrue(singles <= (price(family.fourDose) + 3 * price(VIAL)) * 1.10, "${family.potion}")
        }
    }

    @Test
    fun aPrayerPotionCostsClearlyMoreThanAShark() {
        assertTrue(price(2434) >= price(SHARK) * 3 / 2)
    }
}
