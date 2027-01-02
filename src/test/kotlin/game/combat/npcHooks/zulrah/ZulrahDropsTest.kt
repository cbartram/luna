package game.combat.npcHooks.zulrah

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
 * Kills Zulrah many times, with the table that the loader of the server makes, and counts what she leaves.
 *
 * @author cbartram
 */
class ZulrahDropsTest {

    private companion object {
        const val KILLS = 100_000
        const val SCALES = 8282

        /** A number that no NPC of the game and no other test uses. */
        const val FREE_NPC = NpcDefinition.SIZE - 41

        /** What the Old School RuneScape wiki says for both rolls together, by the numbers of the items or of their notes. */
        val WIKI = mapOf(
            "Tanzanite fang" to (setOf(8284, 8285) to 2.0 / 1024),
            "Magic fang" to (setOf(8289, 8290) to 2.0 / 1024),
            "Serpentine visage" to (setOf(8297, 8298) to 2.0 / 1024),
            "Uncut onyx" to (setOf(6571, 6572) to 2.0 / 1024),
            "Mutagens" to (setOf(8302, 8303) to 1.0 / 3277),
            "Battlestaff" to (setOf(1391, 1392) to 20.0 / 249),
            "Dragon halberd" to (setOf(3204) to 4.0 / 249),
            "Snapdragon" to (setOf(3000, 3001) to 4.0 / 249),
            "Torstol" to (setOf(269, 270) to 4.0 / 249),
            "Palm tree seed" to (setOf(5289) to 12.0 / 249),
            "Magic seed" to (setOf(5316) to 8.0 / 249),
            "Spirit seed" to (setOf(5317) to 2.0 / 249),
            "Snakeskin" to (setOf(6289, 6290) to 22.0 / 249),
            "Runite ore" to (setOf(451, 452) to 22.0 / 249),
            "Pure essence" to (setOf(7936, 7937) to 20.0 / 249),
            "Yew logs" to (setOf(1515, 1516) to 20.0 / 249),
            "Flax" to (setOf(1779, 1780) to 20.0 / 249),
            "Coal" to (setOf(453, 454) to 16.0 / 249),
            "Dragon bones" to (setOf(536, 537) to 16.0 / 249),
            "Teak logs, in place of mahogany logs" to (setOf(6333, 6334) to 16.0 / 249),
            "Raw shark, with the share of the shark lure" to (setOf(383, 384) to 18.0 / 249),
            "Manta ray" to (setOf(391, 392) to 6.0 / 249),
            "Zul-andra teleport" to (setOf(8283) to 30.0 / 249),
            "Antidote++(4)" to (setOf(5952, 5953) to 18.0 / 249),
            "Dragonstone bolt tips" to (setOf(8200) to 16.0 / 249),
            "Grapes" to (setOf(1987, 1988) to 12.0 / 249),
            "Swamp tar" to (setOf(1939) to 10.0 / 249))

        @JvmStatic
        @BeforeAll
        fun table() {
            InventoryProductionFixtures.initialize()
            val loader = Class.forName("engine.combat.drops.NpcDropLoader")
            val script = loader.getConstructor(Array<String>::class.java).newInstance(emptyArray<String>() as Any)
            val source = GsonUtils.readAsType(Path.of("data", "game", "def", "npcs", "drops", "w9_zulrah.jsonc"),
                                              Array<StaticNpcDropTable>::class.java).single()
            // The rare drop table needs more items than the fixtures have, so only its chance is checked.
            assertEquals(2 * 10.0 / 249, source.rareChance!!, 0.00001)
            val copy = StaticNpcDropTable(listOf(FREE_NPC), null, source.name, source.rare, drops = source.drops)
            loader.getMethod("loadTable", StaticNpcDropTable::class.java, ListMultimap::class.java)
                .invoke(script, copy, loader.getMethod("subTablesOf", List::class.java).invoke(script, copy.drops))
        }
    }

    @Test
    fun `a hundred thousand kills land on the rates of the wiki`() {
        val table = DropTableHandler.getDropTable(FREE_NPC)!!
        val dropped = HashMap<Int, Int>()
        var scales = 0L
        repeat(KILLS) {
            val loot = table.roll(null, null)
            loot.forEach { dropped.merge(it.id, 1, Int::plus) }
            val amounts = loot.filter { it.id == SCALES }.map { it.amount }
            assertTrue(amounts.any { it in 100..299 }, "every kill has scales")
            scales += amounts.sum()
        }

        // The wiki's 220 scales for each kill, of which 200 always drop.
        assertEquals(220.0, scales.toDouble() / KILLS, 2.0, "scales")
        assertAll(WIKI.map { (name, rate) ->
            {
                // Two rolls can both give the same item, so the spread is that of the rolls and not of the kills.
                val (ids, chance) = rate
                val spread = sqrt(KILLS * chance)
                assertEquals(KILLS * chance, ids.sumOf { dropped[it] ?: 0 }.toDouble(), 5 * spread, name)
            }
        })
    }
}
