package api.bot.combat

import api.bot.script.InventoryProductionFixtures
import api.drops.DropTableHandler
import api.drops.DropTableItem
import api.drops.GenericDropTables
import api.drops.MergedDropTable
import api.drops.SimpleDropTable
import com.google.common.collect.ListMultimap
import engine.combat.drops.StaticNpcDropTable
import io.luna.game.model.def.NpcDefinition
import io.luna.util.parser.AreaFiles
import io.luna.util.GsonUtils
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import java.nio.file.Path

/**
 * The value of a kill against small tables, and against the figures that an independent reading of the drop files
 * gives for some monsters.
 *
 * @author cbartram
 */
internal class KillValueTest {

    companion object {
        private const val COINS = 995
        private const val BONES = 526
        private const val FEATHER = 314
        private const val DELTA = 1e-9

        /** Numbers that no NPC of the game and no other test uses, for the tables loaded here. */
        private const val FIRST_FREE = NpcDefinition.SIZE - 20

        /** Monsters without the rare table, whose notes the items of the test do not have. */
        private val MONSTERS = listOf(941, 100, 101, 1)

        @JvmStatic
        @BeforeAll
        fun tables() {
            InventoryProductionFixtures.initialize()
            // The loader of the server, without its launch event.
            val loader = Class.forName("engine.combat.drops.NpcDropLoader")
            val script = loader.getConstructor(Array<String>::class.java).newInstance(emptyArray<String>() as Any)
            val subTablesOf = loader.getMethod("subTablesOf", List::class.java)
            val loadTable = loader.getMethod("loadTable", StaticNpcDropTable::class.java, ListMultimap::class.java)
            val all = GsonUtils.GSON.fromJson(AreaFiles.read(Path.of("data/game/def/npcs/drops.jsonc")),
                Array<StaticNpcDropTable>::class.java)
            MONSTERS.forEachIndexed { index, npc ->
                val source = all.single { npc in it.ids }
                val copy = StaticNpcDropTable(listOf(FIRST_FREE + index), null, "Monster $npc", source.rare,
                    source.gemChance, source.rareChance, source.drops)
                loadTable.invoke(script, copy, subTablesOf.invoke(script, copy.drops))
            }
        }

        private fun loaded(npc: Int) = FIRST_FREE + MONSTERS.indexOf(npc)
    }

    private fun table(vararg subs: List<DropTableItem>) = MergedDropTable(subs.map { SimpleDropTable(it) })

    private fun item(id: Int, chance: Double, amount: IntRange = 1..1) = DropTableItem(id, amount, chance)

    @Test
    fun certainItemsComeAlwaysAndOneOfTheOthersIsPicked() {
        val drops = table(listOf(item(BONES, 1.0), item(FEATHER, 0.25, 5..15), item(COINS, 0.5, 100..100),
            item(-1, 0.25)))

        val amounts = KillValue.amounts(drops)

        assertEquals(mapOf(BONES to 1.0, FEATHER to 2.5, COINS to 50.0), amounts)
        assertEquals(50.0 + 2.5 * 4 + 30, KillValue.value(amounts) { if (it == FEATHER) 4 else 30 }, DELTA)
    }

    @Test
    fun weightsAboveOneAreSharedOut() {
        val amounts = KillValue.amounts(table(listOf(item(BONES, 0.75), item(FEATHER, 0.75))))

        assertEquals(0.5, amounts.getValue(BONES), DELTA)
        assertEquals(0.5, amounts.getValue(FEATHER), DELTA)
    }

    @Test
    fun aWantedItemMayComeFromEverySubTable() {
        val drops = table(listOf(item(FEATHER, 0.5)), listOf(item(FEATHER, 0.5), item(BONES, 0.25)))

        assertEquals(0.75, KillValue.chance(drops, FEATHER), DELTA)
        assertEquals(0.25, KillValue.chance(drops, BONES), DELTA)
        assertEquals(0.0, KillValue.chance(drops, COINS), DELTA)
    }

    @Test
    fun aDropThatTheKillsAreUnlikelyToSeeIsLeftOut() {
        val drops = table(listOf(item(BONES, 1.0), item(FEATHER, 0.1, 10..10), item(COINS, 0.5, 10..10)),
            listOf(item(COINS, 0.01, 3000..3000)))

        // Ten kills see a feather with a chance of 65 percent, and the coins of the second table with one of 10.
        assertEquals(mapOf(BONES to 1.0, FEATHER to 1.0, COINS to 5.0), KillValue.likely(drops, 10.0))
        assertEquals(mapOf(BONES to 1.0, COINS to 5.0), KillValue.likely(drops, 3.0))
        assertEquals(mapOf(BONES to 1.0, FEATHER to 1.0, COINS to 35.0), KillValue.likely(drops, 100.0))
    }

    @Test
    fun theSharedTablesCount() {
        val drops = MergedDropTable(listOf(GenericDropTables.gemDropTable(1.0)))

        // The weights of the gem table add up to 130, so the server gives an uncut sapphire 32 times in 130, when the
        // mega rare table is not rolled instead.
        assertEquals(127.0 / 128 * 32 / 130, KillValue.amounts(drops).getValue(1623), DELTA)
    }

    @Test
    fun theFiguresOfSomeMonstersAreThoseOfTheDropFiles() {
        check(941, items = 42, coins = 55.2421875, others = 7.958736561188357)
        check(100, items = 19, coins = 3.6015625, others = 2.15645)
        check(101, items = 31, coins = 3.875, others = 1.8361380230715252)
        check(1, items = 27, coins = 1.5546875, others = 3.038936594149658)
        val greenDragon = KillValue.amounts(loaded(941))
        assertEquals(1.0, greenDragon.getValue(536), DELTA)
        assertEquals(1.0, greenDragon.getValue(1753), DELTA)
    }

    @Test
    fun aMonsterWithoutDropsIsWorthNothing() {
        assertEquals(0.0, KillValue.value(FIRST_FREE - 1) { 100 }, DELTA)
        assertEquals(0.0, KillValue.chance(FIRST_FREE - 1, COINS), DELTA)
        assertEquals(1.0, KillValue.chance(loaded(941), 536), DELTA)
        assertEquals(DropTableHandler.getDropTable(loaded(941))!!.let(KillValue::amounts),
            KillValue.amounts(loaded(941)))
    }

    private fun check(npc: Int, items: Int, coins: Double, others: Double) {
        val amounts = KillValue.amounts(loaded(npc))
        assertEquals(items, amounts.size, "items of $npc")
        assertEquals(coins, amounts.getValue(COINS), 1e-6, "coins of $npc")
        assertEquals(others, amounts.filterKeys { it != COINS }.values.sum(), 1e-6, "other items of $npc")
    }
}
