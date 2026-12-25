package api.drops

import api.bot.script.InventoryProductionFixtures
import io.luna.game.model.def.NoteDefinition
import io.luna.game.model.item.Equipment
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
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
        private const val RING_OF_WEALTH = 2572
        private const val UNCUT_SAPPHIRE = 1623
        private const val UNCUT_EMERALD = 1621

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

    private val npc = mock(Npc::class.java)

    private fun player(ring: Boolean): Player {
        val equipment = mock(Equipment::class.java)
        `when`(equipment.contains(RING_OF_WEALTH)).thenReturn(ring)
        val player = mock(Player::class.java)
        `when`(player.equipment).thenReturn(equipment)
        return player
    }

    private fun megaRares() = GenericDropTables.megaRareDropTable().computePossibleItems().filterNot { it.isNothing() }

    @Test
    fun aRingOfWealthLeavesNoRollEmpty() {
        val wearer = player(ring = true)
        val tables = listOf(GenericDropTables.gemDropTable(), GenericDropTables.rareDropTable(),
                            GenericDropTables.megaRareDropTable())
        for (table in tables) {
            // A kill passes the dead NPC first, and everything else passes the player first.
            for ((mob, source) in listOf<Pair<Mob, Mob>>(npc to wearer, wearer to npc)) {
                repeat(2_000) { assertEquals(1, table.roll(mob, source).size, table.name) }
            }
        }
    }

    @Test
    fun itemsKeepTheirOddsAmongEachOtherWithARing() {
        val megaRares = GenericDropTables.megaRareDropTable().computeTable(npc, player(ring = true))
        assertEquals(1.0, megaRares.sumOf { it.chance }, 1e-9)
        for ((item, weight) in megaRares.zip(listOf(8, 4, 3))) assertEquals(weight / 15.0, item.chance, 1e-9)
        val gems = generateSequence { GenericDropTables.gemDropTable().computeTable(npc, player(ring = true)) }
            .first { list -> list.any { it.id == UNCUT_SAPPHIRE } }.associate { it.id to it.chance }
        assertEquals(1.0, gems.values.sum(), 1e-9)
        assertEquals(2.0, gems.getValue(UNCUT_SAPPHIRE) / gems.getValue(UNCUT_EMERALD), 1e-9)
    }

    @Test
    fun aRingOfWealthBringsTheMegaRareItemsOfTheRareTable() {
        val wearer = player(ring = true)
        val rare = GenericDropTables.rareDropTable()
        val wanted = megaRares().map { it.id }.toSet()
        val found = (1..ROLLS).count { rare.roll(npc, wearer).single().id in wanted }
        // 15 of 128 rolls pick the mega rare table, and one in 65 of the 20 that pick the gem table.
        val chance = (15 + 20.0 / 65) / 128
        assertEquals(ROLLS * chance, found.toDouble(), 5 * sqrt(ROLLS * chance * (1 - chance)))
    }

    @Test
    fun aKillerWithoutTheRingStillFindsNothingAtTimes() {
        val table = GenericDropTables.megaRareDropTable()
        assertTrue(table.computeTable(npc, player(ring = false)).any { it.isNothing() })
        assertEquals(table.computePossibleItems().map { it.chance }, table.computeTable(npc, player(ring = false)).map { it.chance })
    }
}
