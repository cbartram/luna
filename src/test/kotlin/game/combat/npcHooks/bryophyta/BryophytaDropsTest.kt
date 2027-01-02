package game.combat.npcHooks.bryophyta

import engine.combat.drops.StaticNpcDrop
import engine.combat.drops.StaticNpcDropTable
import io.luna.util.GsonUtils
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertAll
import java.nio.file.Path

/**
 * Compares the drops of Bryophyta and the loot of her chest with the Old School RuneScape wiki.
 *
 * @author cbartram
 */
class BryophytaDropsTest {

    private val table = GsonUtils.readAsType(Path.of("data", "game", "def", "npcs", "drops", "w9_bryophyta.jsonc"),
                                             Array<StaticNpcDropTable>::class.java).single()
    private val chest = table.chestDrops!!

    private fun List<StaticNpcDrop>.chance(id: Int) = filter { it.id == id }.sumOf { it.rarity }

    private fun check(drops: List<StaticNpcDrop>, rates: Map<Int, Double>) = assertAll(rates.map { (id, rate) ->
        { assertEquals(rate, drops.chance(id), 0.0001, "item $id") }
    })

    @Test
    fun `a kill has the rates of the wiki`() = check(table.drops, mapOf(
        532 to 1.0, // Big bones
        1179 to 5.0 / 128, // Black sq shield
        563 to 4.0 / 128, // Law rune
        995 to 39.0 / 128, // Coins
        2353 to 6.0 / 128, // Steel bar
        561 to 3.0 / 128, // Nature rune
        6800 to 1.0 / 5000)) // Giant champion scroll

    @Test
    fun `the chest has the rates of the wiki`() = check(chest, mapOf(
        8214 to 1.0 / 118, // Bryophyta's essence
        8213 to 1.0 / 16, // Mossy key
        1303 to 6.0 / 118, // Rune longsword
        561 to 8.0 / 118, // Nature rune
        2363 to 6.0 / 118, // Runite bar
        1391 to 3.0 / 118, // Battlestaff
        1617 to 4.0 / 118, // Uncut diamond
        995 to 7.0 / 118)) // Coins

    @Test
    fun `no roll has more chances than there are`() {
        for (drops in listOf(table.drops, chest)) {
            for ((number, roll) in drops.groupBy { it.table }) {
                val sum = roll.sumOf { it.rarity }
                assertTrue(sum <= 1.0001, "table $number has $sum")
            }
        }
    }
}
