package game.content.mortton

import io.luna.game.model.item.Item
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.random.Random

/**
 * Checks the rolls on the drop tables of the Shade chests.
 *
 * @author cbartram
 */
class ShadeChestTablesTest {

    private val tables = listOf(ShadeChestTables.BRONZE, ShadeChestTables.STEEL, ShadeChestTables.BLACK,
                                ShadeChestTables.SILVER)

    @Test
    fun everyColourOfEveryTierHasRewards() {
        for (table in tables) {
            assertTrue(table.all { it.weights.size == 5 })
            for (colour in 0 until 5) {
                assertTrue(table.sumOf { it.weights[colour] } > 80_000)
            }
        }
    }

    @Test
    fun aClueThatCannotBeGivenRollsAnotherReward() {
        val random = Random(1)
        for (table in tables) {
            val rewards = List(5000) { ShadeRewards.roll(table, it % 5, random) { null } }
            val items = table.filter { it.id >= 0 }.map { it.id }.toSet()
            assertTrue(rewards.all { it.id in items && it.amount > 0 })
        }
    }

    @Test
    fun aClueIsTheRewardWhenItCanBeGiven() {
        val clue = Item(995)
        val clues = ShadeChestTables.BRONZE.filter { it.id < 0 }
        assertEquals(clue, ShadeRewards.roll(clues, 0, Random(1)) { clue })
    }
}
