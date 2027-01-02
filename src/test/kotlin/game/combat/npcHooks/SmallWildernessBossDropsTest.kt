package game.combat.npcHooks

import api.bot.script.InventoryProductionFixtures
import api.drops.DropTableHandler
import com.google.common.collect.ListMultimap
import engine.combat.drops.StaticNpcDropTable
import io.luna.game.model.def.NpcDefinition
import io.luna.util.GsonUtils
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertAll
import java.nio.file.Path
import kotlin.math.sqrt

/**
 * Kills Artio, Calvar'ion and Spindel many times, with the tables that the loader of the server makes, and counts what
 * they leave.
 *
 * @author cbartram
 */
class SmallWildernessBossDropsTest {

    private companion object {
        const val KILLS = 100_000

        /** The first of three numbers that no NPC of the game and no other test uses. */
        const val FREE_NPC = NpcDefinition.SIZE - 33

        const val DRAGON_2H_SWORD = 7158
        const val DRAGON_PICKAXE = 7963

        /** The chance of any unique item, which the Old School RuneScape wiki rolls before the main table. */
        const val ANY_UNIQUE = 2.0 / 358 + 1.0 / 618 + 1.0 / 716 + 1.0 / 912

        @JvmStatic
        @BeforeAll
        fun fixtures() = InventoryProductionFixtures.initialize()
    }

    /** The chance of a main drop with the given [weight] out of 128. */
    private fun main(weight: Int) = weight / 128.0 * (1 - ANY_UNIQUE)

    /**
     * Loads the table [file] for the free NPC [npc] and rolls it for every kill.
     *
     * @return How often each item dropped, and how many kills gave more than one unique item.
     */
    private fun kill(file: String, npc: Int, uniques: Set<Int>): Pair<Map<Int, Int>, Int> {
        val loader = Class.forName("engine.combat.drops.NpcDropLoader")
        val script = loader.getConstructor(Array<String>::class.java).newInstance(emptyArray<String>() as Any)
        val source = GsonUtils.readAsType(Path.of("data", "game", "def", "npcs", "drops", file),
                                          Array<StaticNpcDropTable>::class.java).single()
        val copy = StaticNpcDropTable(listOf(npc), null, source.name, source.rare, source.gemChance, source.rareChance,
                                      source.drops)
        loader.getMethod("loadTable", StaticNpcDropTable::class.java, ListMultimap::class.java)
            .invoke(script, copy, loader.getMethod("subTablesOf", List::class.java).invoke(script, copy.drops))
        val table = DropTableHandler.getDropTable(npc)!!
        val dropped = HashMap<Int, Int>()
        var several = 0
        repeat(KILLS) {
            val loot = table.roll(null, null).map { it.id }
            loot.forEach { dropped.merge(it, 1, Int::plus) }
            if (loot.count { it in uniques } > 1) several++
        }
        return dropped to several
    }

    /**
     * Checks the table [file] against the unique items [claw], [ring] and [piece] of its boss, the supplies with the chance
     * [supply] each, and the [others] by the numbers of the items or of their notes.
     */
    private fun check(file: String, npc: Int, claw: Int, ring: Int, piece: Int, supply: Double,
                      others: Map<Set<Int>, Double>) {
        val uniques = mapOf(DRAGON_2H_SWORD to 1.0 / 358, DRAGON_PICKAXE to 1.0 / 358, claw to 1.0 / 618,
                            ring to 1.0 / 716, piece to 1.0 / 912)
        val (dropped, several) = kill(file, npc, uniques.keys)
        val rates = uniques.mapKeys { setOf(it.key) } + others +
            setOf(8040, 8038, 8044, 8042, 171, 7997).associate { setOf(it, it + 1) to supply }

        assertEquals(KILLS, dropped[532], "big bones")
        assertEquals(0, several, "kills with more than one unique item")
        assertAll(rates.map { (ids, chance) ->
            {
                val spread = sqrt(KILLS * chance * (1 - chance))
                assertEquals(KILLS * chance, ids.sumOf { dropped[it] ?: 0 }.toDouble(), 5 * spread, "item $ids")
            }
        })
        val unique = uniques.keys.sumOf { dropped[it] ?: 0 }
        assertTrue(unique in (KILLS * ANY_UNIQUE * 0.8).toInt()..(KILLS * ANY_UNIQUE * 1.2).toInt(), "$unique unique items")
    }

    @Test
    fun `Artio drops at the rates of the wiki`() =
        check("w8_artio.jsonc", FREE_NPC, claw = 8170, ring = 8174, piece = 8164, supply = 1.0 / 18, others = mapOf(
            setOf(995) to main(21), setOf(1275, 1276) to main(12), setOf(565) to main(7), setOf(566) to main(5),
            setOf(2) to main(4), setOf(536, 537) to main(3), setOf(1631, 1632) to main(2), setOf(5289) to main(1)))

    @Test
    fun `Calvar'ion drops at the rates of the wiki`() =
        // His super restores stand for the Sanfew serum too.
        check("w8_calvarion.jsonc", FREE_NPC + 1, claw = 8155, ring = 8160, piece = 8166, supply = 1.0 / 18, others = mapOf(
            setOf(995) to main(21), setOf(1275, 1276) to main(12), setOf(565) to main(7), setOf(444, 445) to main(6),
            setOf(3024, 3025) to main(10), setOf(4675) to main(3), setOf(2970, 2971) to main(2), setOf(5289) to main(1)))

    @Test
    fun `Spindel drops at the rates of the wiki`() =
        check("w8_spindel.jsonc", FREE_NPC + 2, claw = 8172, ring = 8176, piece = 8168, supply = 5.0 / 54, others = mapOf(
            setOf(995) to main(21), setOf(1275, 1276) to main(12), setOf(1617, 1618) to main(8), setOf(565) to main(7),
            setOf(868) to main(5), setOf(223, 224) to main(3), setOf(1631, 1632) to main(2), setOf(464) to 1.0 / 5))
}
