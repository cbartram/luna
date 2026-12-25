package api.drops

import api.bot.script.InventoryProductionFixtures
import engine.combat.drops.StaticNpcDrop
import engine.combat.drops.StaticNpcDropRoll
import game.content.randomEvents.ZombieDropTable
import game.player.command.DropRates
import io.luna.game.model.Entity
import io.luna.game.model.mob.Mob
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

/**
 * Checks what multipliers do to the chances of drop tables, and that tables roll the way these say.
 *
 * @author cbartram
 */
class DropBoostTest {

    companion object {
        private const val WHIP = 4151
        private const val BONES = 526
        private const val COINS = 995
        private const val FEATHER = 314
        private const val NOTHING = -1
        private const val DELTA = 1e-9

        @JvmStatic
        @BeforeAll
        fun initialize() = InventoryProductionFixtures.initialize()
    }

    private fun item(id: Int, chance: Double) = DropTableItem(id, 1, chance)

    private fun boosted(multiplier: Double, vararg items: DropTableItem): Map<Int, Double> =
        SimpleDropTable(items.toList()).boosted(DropBoost(setOf(WHIP), multiplier)).computePossibleItems()
            .associate { it.id to it.chance }

    private fun assertChances(expected: Map<Int, Double>, actual: Map<Int, Double>) {
        assertEquals(expected.keys, actual.keys)
        expected.forEach { (item, chance) -> assertEquals(chance, actual.getValue(item), DELTA, "$item") }
    }

    @Test
    fun theRoomComesFromWhatGivesNothingFirst() {
        assertChances(mapOf(BONES to 1.0, WHIP to 0.1, COINS to 0.5),
            boosted(10.0, item(BONES, 1.0), item(WHIP, 0.01), item(COINS, 0.5), item(NOTHING, 0.49)))
        assertChances(mapOf(WHIP to 0.05), boosted(5.0, item(WHIP, 0.01)))
    }

    @Test
    fun otherItemsGiveUpTheSameShareOnceNothingIsLeft() {
        assertChances(mapOf(WHIP to 0.4, COINS to 0.4, FEATHER to 0.2),
            boosted(4.0, item(WHIP, 0.1), item(COINS, 0.6), item(FEATHER, 0.3)))
    }

    @Test
    fun aRollGivesOneItemAtMost() {
        assertChances(mapOf(BONES to 1.0, WHIP to 1.0, COINS to 0.0),
            boosted(10.0, item(BONES, 1.0), item(WHIP, 0.25), item(COINS, 0.5)))
        val two = SimpleDropTable(listOf(item(WHIP, 0.3), item(FEATHER, 0.1), item(COINS, 0.6)))
            .boosted(DropBoost(setOf(WHIP, FEATHER), 5.0)).computePossibleItems().associate { it.id to it.chance }
        assertChances(mapOf(WHIP to 0.75, FEATHER to 0.25, COINS to 0.0), two)
    }

    @Test
    fun chancesOfMoreThanOneAreWeights() {
        // Together they are 2, so that the first is a quarter of all rolls.
        assertChances(mapOf(WHIP to 0.5, COINS to 0.3, FEATHER to 0.2),
            boosted(2.0, item(WHIP, 0.5), item(COINS, 0.9), item(FEATHER, 0.6)))
    }

    @Test
    fun aMultiplierBelowOneMakesThemRarerAndZeroTurnsThemOff() {
        assertChances(mapOf(WHIP to 0.05, COINS to 0.9), boosted(0.5, item(WHIP, 0.1), item(COINS, 0.9)))
        assertChances(mapOf(WHIP to 0.0, COINS to 0.9), boosted(0.0, item(WHIP, 0.1), item(COINS, 0.9)))
    }

    @Test
    fun tablesWithoutSuchItemsStayTheSame() {
        val boost = DropBoost(setOf(WHIP), 5.0)
        val always = SimpleDropTable(listOf(item(WHIP, 1.0), item(COINS, 0.5)))
        val gems = GenericDropTables.gemDropTable(0.5)
        val merged = MergedDropTable(listOf(always, gems, ZombieDropTable))
        assertSame(always, always.boosted(boost))
        assertSame(gems, gems.boosted(DropBoost(gems.computePossibleItems().map { it.id }.toSet(), 5.0)))
        assertSame(ZombieDropTable, ZombieDropTable.boosted(DropBoost(setOf(COINS), 5.0)))
        assertSame(merged, merged.boosted(boost))
        assertSame(always, always.boosted(DropBoost(setOf(COINS), 1.0)))
    }

    @Test
    fun jewelsOfTheSameRollMakeRoomAsWell() {
        val sapphire = 1623
        val table = StaticNpcDropRoll(listOf(StaticNpcDrop(WHIP, "Abyssal whip", "1", false, 0.2, 1),
            StaticNpcDrop(-1, "Jewel", "1", false, 0.8, 1, "JEWEL")))
        val normal = table.computePossibleItems().associate { it.id to it.chance }
        val rates = DropRates.of(table.boosted(DropBoost(setOf(WHIP), 4.0))).associate { it.id to it.chance }
        assertEquals(0.8, rates.getValue(WHIP), DELTA)
        assertEquals(1.0, rates.values.sum(), DELTA)
        assertEquals(normal.getValue(sapphire) / normal.getValue(830), rates.getValue(sapphire) / rates.getValue(830), DELTA)
    }

    @Test
    fun rollsGiveWhatTheChancesSay() {
        val items = listOf(item(BONES, 1.0), item(WHIP, 0.02), item(COINS, 0.7), item(NOTHING, 0.28))
        val own = object : DropTable() {
            override fun computeTable(mob: Mob?, source: Entity?) = items
            override fun computePossibleItems() = items
        }
        val kills = 200_000
        for (table in listOf(SimpleDropTable(items), own)) {
            val merged = MergedDropTable(listOf(table)).boosted(DropBoost(setOf(WHIP), 20.0))
            val dropped = HashMap<Int, Int>()
            repeat(kills) { merged.roll(null, null).forEach { dropped.merge(it.id, 1, Int::plus) } }
            assertEquals(kills, dropped[BONES])
            assertEquals(0.4, dropped.getValue(WHIP).toDouble() / kills, 0.01)
            assertEquals(0.6, dropped.getValue(COINS).toDouble() / kills, 0.01)
        }
    }
}
