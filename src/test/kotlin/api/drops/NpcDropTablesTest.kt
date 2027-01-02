package api.drops

import api.bot.script.InventoryProductionFixtures
import io.luna.game.model.def.NpcDefinition
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

/**
 * Checks which monsters give their unique drops how often.
 *
 * @author cbartram
 */
class NpcDropTablesTest {

    companion object {
        private const val WHIP = 4151
        private const val BONES = 526
        private const val COINS = 995
        private const val FEATHER = 314
        private const val CLUB = 4153
        private const val DEMON = 7001
        private const val GOBLIN = 7002
        private const val STRONG_GOBLIN = 7003
        private const val DELTA = 1e-9

        /** An NPC of the game without a drop table of its own. */
        private const val NPC = NpcDefinition.SIZE - 2

        @JvmStatic
        @BeforeAll
        fun initialize() = InventoryProductionFixtures.initialize()
    }

    private val names = mapOf(DEMON to "Abyssal demon", GOBLIN to "Goblin", STRONG_GOBLIN to "goblin")

    private fun merged(vararg items: DropTableItem) = MergedDropTable(listOf(SimpleDropTable(items.toList())))

    private fun item(id: Int, chance: Double) = DropTableItem(id, 1, chance)

    private val normal = mapOf(DEMON to merged(item(BONES, 1.0), item(WHIP, 0.01), item(COINS, 0.1)),
        GOBLIN to merged(item(BONES, 1.0), item(FEATHER, 0.02)), STRONG_GOBLIN to merged(item(COINS, 0.1), item(FEATHER, 0.03)))

    private fun tables(multipliers: DropMultipliers, chosen: Map<Int, Set<Int>> = emptyMap()) =
        NpcDropTables(normal, multipliers, chosen, names = names::get)

    private fun NpcDropTables.chance(npc: Int, item: Int) = current.getValue(npc).single { it.id == item }.chance

    @AfterEach
    fun resetHandler() {
        DropTableHandler.multipliers = DropMultipliers()
        DropTableHandler.chosenUniques = emptyMap()
    }

    @Test
    fun anItemThatIsOnlyInTheChestIsUniqueToo() {
        val chests = mapOf(DEMON to merged(item(COINS, 0.2), item(CLUB, 0.02)))
        val tables = NpcDropTables(normal, DropMultipliers(everywhere = 3.0), chests = chests, names = names::get)
        assertTrue(CLUB in tables.uniques.getValue(DEMON))
        val chances = tables.currentInChests.getValue(DEMON).computePossibleItems().associate { it.id to it.chance }
        assertEquals(0.06, chances.getValue(CLUB), DELTA)
        assertEquals(0.2, chances.getValue(COINS), DELTA)
        assertTrue(tables.current.getValue(DEMON).computePossibleItems().none { it.id == CLUB })
    }

    @Test
    fun theTableForFightersHasTheSameUniqueDropsAndMultiplier() {
        val fighters = mapOf(DEMON to merged(item(COINS, 0.2), item(WHIP, 0.02)))
        val tables = NpcDropTables(normal, DropMultipliers(everywhere = 3.0), fighters = fighters, names = names::get)
        assertEquals(setOf(DEMON), tables.currentForFighters.keys)
        val chances = tables.currentForFighters.getValue(DEMON).computePossibleItems().associate { it.id to it.chance }
        assertEquals(0.06, chances.getValue(WHIP), DELTA)
        assertEquals(0.2, chances.getValue(COINS), DELTA)
        assertTrue(WHIP in tables.uniques.getValue(DEMON))
    }

    @Test
    fun onlyUniqueDropsAreMultipliedForEveryMonster() {
        val tables = tables(DropMultipliers(5.0))
        assertEquals(mapOf(DEMON to setOf(WHIP), GOBLIN to setOf(FEATHER), STRONG_GOBLIN to setOf(FEATHER)), tables.uniques)
        assertEquals(0.05, tables.chance(DEMON, WHIP), DELTA)
        assertEquals(0.1, tables.chance(DEMON, COINS), DELTA)
        assertEquals(0.1, tables.chance(GOBLIN, FEATHER), DELTA)
        assertEquals(0.15, tables.chance(STRONG_GOBLIN, FEATHER), DELTA)
        assertEquals(0.01, normal.getValue(DEMON).single { it.id == WHIP }.chance)
    }

    @Test
    fun aMonsterCanHaveItsOwnMultiplier() {
        val tables = tables(DropMultipliers(1.0, mapOf(" GOBLIN " to 10.0)))
        assertSame(normal.getValue(DEMON), tables.current.getValue(DEMON))
        assertEquals(0.2, tables.chance(GOBLIN, FEATHER), DELTA)
        assertEquals(0.3, tables.chance(STRONG_GOBLIN, FEATHER), DELTA)
        assertEquals(10.0, tables.multiplierOf(GOBLIN))

        val kept = tables(DropMultipliers(5.0, mapOf("Goblin" to 1.0)))
        assertSame(normal.getValue(GOBLIN), kept.current.getValue(GOBLIN))
        assertEquals(0.05, kept.chance(DEMON, WHIP), DELTA)
    }

    @Test
    fun chosenDropsAreMultipliedInsteadOfTheOnesThatWereFound() {
        val tables = tables(DropMultipliers(2.0), mapOf(DEMON to setOf(COINS), GOBLIN to emptySet()))
        assertEquals(0.01, tables.chance(DEMON, WHIP), DELTA)
        assertEquals(0.2, tables.chance(DEMON, COINS), DELTA)
        assertSame(normal.getValue(GOBLIN), tables.current.getValue(GOBLIN))
        assertEquals(setOf(FEATHER), tables.uniquesOf("goblin "))
        assertEquals(emptySet<Int>(), tables.uniquesOf("Dragon"))
    }

    @Test
    fun multipliersCanBeChangedOneByOne() {
        val multipliers = DropMultipliers(2.0).with("Goblin", 10.0).withEverywhere(3.0)
        assertEquals(10.0, multipliers.of("goblin"))
        assertEquals(3.0, multipliers.of("Abyssal demon"))
        assertEquals(3.0, multipliers.with("GOBLIN", null).of("goblin"))
        assertThrows(IllegalArgumentException::class.java) { DropMultipliers(-1.0) }
        assertThrows(IllegalArgumentException::class.java) { DropMultipliers(1.0, mapOf("Goblin" to Double.NaN)) }
        assertEquals(listOf("5x", "2.5x", "10x", "0x"), listOf(5.0, 2.5, 10.0, 0.0).map(DropMultipliers::format))
    }

    @Test
    fun aKillRollsOnTheChangedTableFromThenOn() {
        if (DropTableHandler.getDropTable(NPC) == null) {
            DropTableHandler.createNpc(NPC) { table { WHIP x 1 chance 0.01 } }
        }
        val before = DropTableHandler.getNpcDropTables()
        assertSame(before, DropTableHandler.getNpcDropTables())
        assertSame(before.normal[NPC], DropTableHandler.getDropTable(NPC))
        DropTableHandler.chosenUniques = mapOf(NPC to setOf(WHIP))
        DropTableHandler.multipliers = DropMultipliers(5.0)
        assertNotSame(before, DropTableHandler.getNpcDropTables())
        assertEquals(0.05, DropTableHandler.getDropTable(NPC)!!.single().chance, DELTA)
        DropTableHandler.multipliers = DropMultipliers()
        assertSame(before.normal[NPC], DropTableHandler.getDropTable(NPC))
        assertNull(DropTableHandler.getDropTable(NpcDefinition.SIZE + 1))
    }
}
