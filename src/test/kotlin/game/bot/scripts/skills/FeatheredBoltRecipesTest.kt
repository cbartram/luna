package game.bot.scripts.skills

import api.bot.script.InventoryProductionFixtures
import api.predef.*
import engine.bot.coordinator.skill.ProductionCatalogue
import engine.bot.coordinator.skill.SmithingScriptFactory
import game.skill.fletching.bolts.FeatheredBolt
import game.skill.fletching.darts.Dart
import game.skill.smithing.smithBar.SmithingTable
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

/**
 * Tests that bots can plan both steps of the bolts from iron to runite, from the bar to the feathers.
 *
 * @author cbartram
 */
class FeatheredBoltRecipesTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun definitions() = InventoryProductionFixtures.initialize()
    }

    private fun recipes(skill: Int) = InventoryProductionFixtures.bot().let { bot ->
        ProductionCatalogue.bySkill.getValue(skill).mapNotNull { it.describe(bot) }
    }

    @Test
    fun `bots smith ten unfinished bolts from one bar`() {
        val smithing = recipes(SKILL_SMITHING)
        for (bolt in FeatheredBolt.entries) {
            val recipe = smithing.single { bolt.unfinished in it.products }
            assertEquals(10, recipe.products[bolt.unfinished], bolt.name)
            assertEquals(1, recipe.materials.values.single(), bolt.name)
        }
    }

    @Test
    fun `bots smith them for training and for profit, but not the bronze wire beside them`() {
        val bolts = FeatheredBolt.entries.map { it.unfinished }.toSet()
        for (list in listOf(SmithingScriptFactory.TRAINING, SmithingScriptFactory.PROFIT)) {
            assertEquals(bolts, SmithingTable.OTHER.items.filter { it in list }.map { it.item.id }.toSet())
        }
    }

    @Test
    fun `bots add one feather to each unfinished bolt`() {
        val fletching = recipes(SKILL_FLETCHING)
        for (bolt in FeatheredBolt.entries) {
            val recipe = fletching.single { bolt.id in it.products }
            assertEquals(mapOf(Dart.FEATHER to 1, bolt.unfinished to 1), recipe.materials, bolt.name)
            assertEquals(mapOf(bolt.id to 1), recipe.products, bolt.name)
            assertEquals(bolt.level, recipe.level, bolt.name)
            assertEquals(bolt.exp, recipe.experience, bolt.name)
        }
    }

    @Test
    fun `every ammunition recipe has a key of its own`() {
        val keys = FletchAmmunitionBotScript.RECIPES.keys
        assertEquals(FeatheredBolt.entries.map { "FEATHERED:${it.name}" }, keys.filter { it.startsWith("FEATHERED:") })
        assertEquals(keys.size, FletchAmmunitionBotScript.RECIPES.values.map { it.used to it.target }.distinct().size)
    }
}
