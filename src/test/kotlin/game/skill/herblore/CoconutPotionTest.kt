package game.skill.herblore

import engine.bot.coordinator.skill.ScriptFixtures
import game.player.item.consume.potion.Potion
import game.skill.herblore.coconutMilk.CoconutPotion
import game.skill.herblore.makePotion.FinishedPotion
import io.luna.game.model.def.ItemDefinition
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

/**
 * Checks the potions that start from coconut milk.
 *
 * @author cbartram
 */
class CoconutPotionTest {

    companion object {
        // The enums read item names, so the fixtures come first.
        init {
            ScriptFixtures.initialize()
        }

        @JvmStatic
        @BeforeAll
        fun fixtures() = ScriptFixtures.initialize()
    }

    private fun name(id: Int) = ItemDefinition.ALL.retrieve(id).name

    @Test
    fun everyCoconutPotionIsFinishedAtItsLevel() {
        for (potion in CoconutPotion.entries) {
            val finished = FinishedPotion.entries.single { it.unf == potion.id }
            assertEquals(potion.level, finished.level, "$potion")
            assertEquals("Unfinished potion", name(potion.id), "$potion")
        }
    }

    @Test
    fun antidotesAreBrewedFromTheirHerbAndRootIntoFourDoses() {
        val recipes = listOf(
            Triple(CoconutPotion.ANTIDOTE_PLUS, FinishedPotion.ANTIDOTE_PLUS, Potion.ANTIDOTE_PLUS),
            Triple(CoconutPotion.ANTIDOTE_PLUS_PLUS, FinishedPotion.ANTIDOTE_PLUS_PLUS, Potion.ANTIDOTE_PLUS_PLUS))
        assertEquals(listOf("Toadflax", "Irit leaf"), recipes.map { name(it.first.ingredient) })
        assertEquals(listOf("Yew roots", "Magic roots"), recipes.map { name(it.second.secondary) })
        assertEquals(listOf(155.0, 177.5), recipes.map { it.second.exp })
        for ((unfinished, finished, potion) in recipes) {
            assertEquals(unfinished.id, finished.unf)
            assertEquals(potion.fourDose, finished.id)
        }
    }
}
