package game.combat.npcHooks.chaosFanatic

import api.bot.script.InventoryProductionFixtures
import com.google.gson.JsonObject
import game.combat.npcHooks.chaosFanatic.ChaosFanaticAttack.Kind
import io.luna.game.model.Position
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Npc
import io.luna.util.GsonUtils
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.nio.file.Path
import java.util.Random

/**
 * Tests which attacks the Chaos Fanatic chooses, where his orbs land, how he disarms and what he leaves.
 *
 * @author cbartram
 */
class ChaosFanaticTest {

    private companion object {
        val DROPS: Path = Path.of("data", "game", "def", "npcs", "drops", "w7_chaos_fanatic.jsonc")
        val SPAWNS: Path = Path.of("data", "game", "world", "npc_spawns", "w7_chaos_fanatic.jsonc")
        const val ODIUM_SHARD = 8147
        const val MALEDICTION_SHARD = 8151
        const val MAGIC_SHORTBOW = 861
        const val RUNE_PLATEBODY = 1127
        const val SHARK = 385

        @JvmStatic
        @BeforeAll
        fun fixtures() = InventoryProductionFixtures.initializeCombat()
    }

    /** Rolls the given number each time. */
    private fun rolling(number: Int) = object : Random() {
        override fun nextInt(bound: Int) = number
    }

    private fun fanatic(life: Int = 1): Npc = mock(Npc::class.java).also { `when`(it.spawnCount).thenReturn(life) }

    private fun read(path: Path) = GsonUtils.readAsType(path, Array<JsonObject>::class.java).toList()

    private val drops = read(DROPS).single()["drops"].asJsonArray.map { it.asJsonObject }

    @Test
    fun `ten of fifteen attacks are standard, four explode and one disarms`() {
        val chosen = (0 until ChaosFanaticAttack.ROLLS).groupingBy { ChaosFanaticAttack.choose(fanatic(), rolling(it)) }
        assertEquals(mapOf(Kind.EXPLOSION to 4, Kind.DISARM to 1, Kind.BOLT to 10), chosen.eachCount())
    }

    @Test
    fun `twelve standard attacks follow an explosion`() {
        val npc = fanatic()
        ChaosFanaticAttack.count(npc, Kind.EXPLOSION)
        repeat(12) {
            assertEquals(Kind.BOLT, ChaosFanaticAttack.choose(npc, rolling(0)))
            ChaosFanaticAttack.count(npc, Kind.BOLT)
        }
        assertEquals(Kind.EXPLOSION, ChaosFanaticAttack.choose(npc, rolling(0)))
    }

    @Test
    fun `he starts his next life rested`() {
        val npc = fanatic(life = 1)
        ChaosFanaticAttack.count(npc, Kind.EXPLOSION)
        `when`(npc.spawnCount).thenReturn(2)
        assertEquals(Kind.EXPLOSION, ChaosFanaticAttack.choose(npc, rolling(0)))
    }

    @Test
    fun `one orb lands on the target and the others near it`() {
        val target = Position(2979, 3840)
        repeat(200) { seed ->
            val tiles = ChaosFanaticAttack.landingTiles(target, Random(seed.toLong()))
            assertEquals(3, tiles.size)
            assertEquals(target, tiles.first())
            assertTrue(tiles.all { it.isWithinDistance(target, 3) })
        }
    }

    @Test
    fun `he takes the weapon first and only if there is room`() {
        val bot = InventoryProductionFixtures.bot()
        val equipment = Equipment(bot)
        `when`(bot.equipment).thenReturn(equipment)
        bot.equipment.set(Equipment.WEAPON, Item(MAGIC_SHORTBOW))
        bot.equipment.set(Equipment.CHEST, Item(RUNE_PLATEBODY))
        assertTrue(ChaosFanaticAttack.disarm(bot, Random(1)))
        assertNull(bot.equipment[Equipment.WEAPON])
        assertEquals(RUNE_PLATEBODY, bot.equipment[Equipment.CHEST]?.id)
        assertEquals(1, bot.inventory.computeAmountForId(MAGIC_SHORTBOW))

        bot.inventory.clear()
        bot.equipment.set(Equipment.WEAPON, Item(MAGIC_SHORTBOW))
        repeat(28) { bot.inventory.add(Item(SHARK)) }
        assertFalse(ChaosFanaticAttack.disarm(bot, Random(1)))
        assertEquals(MAGIC_SHORTBOW, bot.equipment[Equipment.WEAPON]?.id)
        assertEquals(28, bot.inventory.computeAmountForId(SHARK))
    }

    @Test
    fun `he drops the first shard of both wards`() {
        for (shard in listOf(ODIUM_SHARD, MALEDICTION_SHARD)) {
            assertEquals(1 / 256.0, drops.single { it["id"].asInt == shard }["rarity"].asDouble, 1e-9)
        }
    }

    @Test
    fun `his main roll leaves room for the gem and the rare table`() {
        val rolls = drops.filter { it["rarity"].asDouble < 1.0 }.groupBy { it["table"].asInt }
            .mapValues { (_, roll) -> roll.sumOf { it["rarity"].asDouble } }
        assertEquals(120 / 128.0, rolls.getValue(1), 1e-9)
        assertTrue(rolls.values.all { it <= 1.0 })
    }

    @Test
    fun `he stands west of the Lava Maze`() {
        val tile = read(SPAWNS).single()["position"].asJsonObject
        assertEquals(2979 to 3846, tile["x"].asInt to tile["y"].asInt)
    }
}
