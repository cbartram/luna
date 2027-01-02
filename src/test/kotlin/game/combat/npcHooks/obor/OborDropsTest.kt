package game.combat.npcHooks.obor

import api.bot.script.InventoryProductionFixtures
import api.drops.DropTable
import api.drops.DropTableHandler
import com.google.common.collect.ListMultimap
import engine.combat.drops.StaticNpcDropTable
import game.content.giantLairs.GiantKeyDropTable
import game.content.obor.OborLair
import io.luna.game.model.Position
import io.luna.game.model.def.NpcDefinition
import io.luna.game.model.mob.Npc
import io.luna.util.GsonUtils
import org.junit.jupiter.api.assertAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.nio.file.Path
import kotlin.math.sqrt

/**
 * Kills Obor and opens his chest many times, with the tables that the loader of the server makes, and counts the loot.
 *
 * @author cbartram
 */
class OborDropsTest {

    private companion object {

        const val TIMES = 100_000

        /** A number that no NPC of the game and no other test uses. */
        const val FREE_NPC = NpcDefinition.SIZE - 41

        /** What the Old School RuneScape wiki says about his kills, by the numbers of the items or of their notes. */
        val KILL = mapOf(
            "Giant key" to (setOf(OborLair.GIANT_KEY) to 1.0 / 16),
            "Iron full helm" to (setOf(1153) to 5.0 / 135),
            "Iron arrow" to (setOf(884) to 6.0 / 135),
            "Law rune" to (setOf(563) to 3.0 / 135),
            "Death rune" to (setOf(560) to 1.0 / 135),
            "Herbs" to (setOf(199, 201, 203, 205, 207, 209, 211, 213, 215, 217, 2485) to 7.0 / 135),
            "Coins" to (setOf(995) to 40.0 / 135),
            "Limpwurt root" to (setOf(225) to 11.0 / 135),
            "Beer" to (setOf(1917) to 6.0 / 135),
            "Uncut sapphire" to (setOf(1623) to 1.0 / 180),
            "Giant champion scroll" to (setOf(6800) to 1.0 / 5000))

        /** What it says about the chest. */
        val CHEST = mapOf(
            "Hill giant club" to (setOf(OborLair.CLUB) to 1.0 / 118),
            "Giant key" to (setOf(OborLair.GIANT_KEY) to 1.0 / 16),
            "Rune kiteshield" to (setOf(1201) to 3.0 / 118),
            "Rune full helm" to (setOf(1163) to 5.0 / 118),
            "Rune med helm" to (setOf(1147) to 6.0 / 118),
            "Rune battleaxe" to (setOf(1373) to 4.0 / 118),
            "Rune 2h sword" to (setOf(1319) to 3.0 / 118),
            "Law rune" to (setOf(563) to 12.0 / 118),
            "Cosmic rune" to (setOf(564) to 12.0 / 118),
            "Chaos rune" to (setOf(562) to 10.0 / 118),
            "Nature rune" to (setOf(561) to 7.0 / 118),
            "Coins" to (setOf(995) to 10.0 / 118),
            "Big bones" to (setOf(532, 533) to 8.0 / 118),
            "Uncut ruby" to (setOf(1619, 1620) to 5.0 / 118),
            "Uncut diamond" to (setOf(1617, 1618) to 5.0 / 118))

        @JvmStatic
        @BeforeAll
        fun tables() {
            InventoryProductionFixtures.initialize()
            val loader = Class.forName("engine.combat.drops.NpcDropLoader")
            val script = loader.getConstructor(Array<String>::class.java).newInstance(emptyArray<String>() as Any)
            val source = GsonUtils.readAsType(Path.of("data", "game", "def", "npcs", "drops", "w9_obor.jsonc"),
                                              Array<StaticNpcDropTable>::class.java).single()
            val copy = StaticNpcDropTable(listOf(FREE_NPC), null, source.name, source.rare, source.gemChance,
                                          source.rareChance, source.drops, null, source.chestDrops)
            loader.getMethod("loadTable", StaticNpcDropTable::class.java, ListMultimap::class.java)
                .invoke(script, copy, loader.getMethod("subTablesOf", List::class.java).invoke(script, copy.drops))
            loader.getMethod("loadChest", StaticNpcDropTable::class.java).invoke(script, copy)
        }
    }

    private fun assertRates(table: DropTable, rates: Map<String, Pair<Set<Int>, Double>>): Map<Int, Int> {
        val dropped = HashMap<Int, Int>()
        repeat(TIMES) { table.roll(null, null).forEach { dropped.merge(it.id, 1, Int::plus) } }
        assertAll(rates.map { (name, rate) ->
            {
                val (ids, chance) = rate
                val spread = sqrt(TIMES * chance * (1 - chance))
                assertEquals(TIMES * chance, ids.sumOf { dropped[it] ?: 0 }.toDouble(), 5 * spread, name)
            }
        })
        return dropped
    }

    @Test
    fun `a hundred thousand kills land on the rates of the wiki`() {
        val dropped = assertRates(DropTableHandler.getDropTable(FREE_NPC)!!, KILL)
        assertEquals(TIMES, dropped[532], "big bones")
        assertEquals(null, dropped[OborLair.CLUB], "the club is only in the chest")
    }

    @Test
    fun `a hundred thousand chests land on the rates of the wiki`() {
        assertRates(DropTableHandler.getChestTable(FREE_NPC)!!, CHEST)
    }

    @Test
    fun `hill giants in the Wilderness give the key twice as often`() {
        val table = GiantKeyDropTable(OborLair.GIANT_KEY, usual = 1.0 / 128, inWilderness = 1.0 / 64)
        fun chanceAt(position: Position): Double {
            val giant = mock(Npc::class.java, RETURNS_DEEP_STUBS)
            `when`(giant.position).thenReturn(position)
            return table.computeTable(giant, null).single().chance
        }
        assertEquals(1.0 / 128, chanceAt(Position(3110, 9840)))
        assertEquals(1.0 / 64, chanceAt(Position(3044, 10314)))
        assertEquals(1.0 / 128, table.computePossibleItems().single().chance)
    }
}
