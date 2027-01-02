package game.combat.npcHooks.venenatis

import api.bot.script.InventoryProductionFixtures
import api.drops.DropTableHandler
import com.google.common.collect.ListMultimap
import engine.combat.drops.StaticNpcDropTable
import io.luna.game.model.def.NpcDefinition
import io.luna.util.GsonUtils
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertAll
import java.nio.file.Path
import kotlin.math.sqrt

/**
 * Kills Venenatis many times, with the table that the loader of the server makes, and counts what she leaves.
 *
 * @author cbartram
 */
class VenenatisDropsTest {

    private companion object {
        const val KILLS = 100_000

        /** A number that no NPC of the game and no other test uses. */
        const val FREE_NPC = NpcDefinition.SIZE - 40

        /** What the Old School RuneScape wiki says, by the numbers of the items or of their notes. */
        val WIKI = mapOf(
            "Fangs of Venenatis" to (setOf(8172) to 1.0 / 196),
            "Dragon 2h sword" to (setOf(7158) to 1.0 / 256),
            "Dragon pickaxe" to (setOf(7963) to 1.0 / 256),
            "Voidwaker gem" to (setOf(8168) to 1.0 / 360),
            "Treasonous ring" to (setOf(8176) to 1.0 / 512),
            "Coins" to (setOf(995) to 10.0 / 126),
            "Rune pickaxe" to (setOf(1275, 1276) to 8.0 / 126),
            "Uncut diamond" to (setOf(1617, 1618) to 8.0 / 126),
            "Blood rune" to (setOf(565) to 7.0 / 126),
            "Gold ore" to (setOf(444, 445) to 6.0 / 126),
            "Rune knife" to (setOf(868) to 5.0 / 126),
            "Dragon dagger" to (setOf(1215, 1216) to 2.0 / 126),
            "Grimy toadflax" to (setOf(3049, 3050) to 1.0 / 126),
            "Super combat potion(2)" to (setOf(7997, 7998) to 1.0 / 18),
            "Strange fruit" to (setOf(464) to 1.0 / 5))

        @JvmStatic
        @BeforeAll
        fun table() {
            InventoryProductionFixtures.initialize()
            val loader = Class.forName("engine.combat.drops.NpcDropLoader")
            val script = loader.getConstructor(Array<String>::class.java).newInstance(emptyArray<String>() as Any)
            val source = GsonUtils.readAsType(Path.of("data", "game", "def", "npcs", "drops", "w8_venenatis.jsonc"),
                                              Array<StaticNpcDropTable>::class.java).single()
            val copy = StaticNpcDropTable(listOf(FREE_NPC), null, source.name, source.rare, source.gemChance,
                                          source.rareChance, source.drops)
            loader.getMethod("loadTable", StaticNpcDropTable::class.java, ListMultimap::class.java)
                .invoke(script, copy, loader.getMethod("subTablesOf", List::class.java).invoke(script, copy.drops))
        }
    }

    @Test
    fun `a hundred thousand kills land on the rates of the wiki`() {
        val table = DropTableHandler.getDropTable(FREE_NPC)!!
        val dropped = HashMap<Int, Int>()
        repeat(KILLS) { table.roll(null, null).forEach { dropped.merge(it.id, 1, Int::plus) } }

        assertEquals(KILLS, dropped[532], "big bones")
        assertAll(WIKI.map { (name, rate) ->
            {
                val (ids, chance) = rate
                val spread = sqrt(KILLS * chance * (1 - chance))
                assertEquals(KILLS * chance, ids.sumOf { dropped[it] ?: 0 }.toDouble(), 5 * spread, name)
            }
        })
    }
}
