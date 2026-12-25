package api.drops

import api.bot.script.InventoryProductionFixtures
import io.luna.game.model.def.NoteDefinition
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import kotlin.math.sqrt

/**
 * Checks what the shared drop tables say about themselves against the way they roll.
 *
 * @author cbartram
 */
class SharedDropTableTest {

    companion object {
        private const val SILVER_ORE = 442
        private const val SILVER_ORE_NOTE = 443
        private const val ROLLS = 100_000

        private lateinit var note: NoteDefinition

        @JvmStatic
        @BeforeAll
        fun initialize() {
            InventoryProductionFixtures.initialize()
            note = NoteDefinition(SILVER_ORE_NOTE, SILVER_ORE)
        }

        @JvmStatic
        @AfterAll
        fun removeNote() = note.close()
    }

    @Test
    fun rollsGiveEachItemAsOftenAsTheListsSay() {
        for (table in listOf(GenericDropTables.gemDropTable(), GenericDropTables.rareDropTable(),
                             GenericDropTables.megaRareDropTable())) {
            val lists = table.computeLists()
            assertEquals(1.0, lists.sumOf { it.first }, 1e-9, table.name)
            val expected = lists.flatMap { (picked, items) ->
                // Chances that add up to more than 1 are weights, see ProbabilityTable.
                val total = maxOf(1.0, items.sumOf { it.chance })
                items.filterNot { it.isNothing() }.map { it.id to picked * it.chance / total }
            }.groupBy({ it.first }, { it.second }).mapValues { it.value.sum() }

            val dropped = HashMap<Int, Int>()
            repeat(ROLLS) { table.roll(null, null).forEach { dropped.merge(it.id, 1, Int::plus) } }

            assertEquals(emptySet<Int>(), dropped.keys - expected.keys, table.name)
            for ((item, chance) in expected) {
                val spread = sqrt(ROLLS * chance * (1 - chance))
                assertEquals(ROLLS * chance, (dropped[item] ?: 0).toDouble(), 5 * spread, "${table.name}: $item")
            }
        }
    }
}
