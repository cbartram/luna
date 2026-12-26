package engine.spawn

import api.bot.script.InventoryProductionFixtures
import api.bot.webwalk.TestCache
import com.google.common.collect.ImmutableList
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import engine.controllers.MultiCombatAreaListener
import game.skill.mining.Ore
import game.skill.slayer.SlayerTaskType
import io.luna.game.cache.Cache
import io.luna.game.cache.codec.MapDecoder
import io.luna.game.cache.codec.ObjectDefinitionDecoder
import io.luna.game.model.Position
import io.luna.game.model.def.GameObjectDefinition
import io.luna.util.parser.impl.ImportedNpcs
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path

/**
 * Checks who lives in the dungeons below Prifddinas and Slepe against the public positions of the Old School game.
 *
 * @author cbartram
 */
class DungeonNpcsTest {

    companion object {

        private const val KURASK = 1608
        private const val DARK_BEAST = 2783

        @JvmStatic
        @BeforeAll
        fun load() = InventoryProductionFixtures.initialize()

        private fun read(path: String): List<JsonObject> =
            Files.newBufferedReader(Path.of(path)).use { JsonParser.parseReader(it) }.asJsonArray.map { it.asJsonObject }

        /**
         * How many of each NPC stand in the squares of [x] and [y] on [plane], by their number in the cache.
         */
        private fun count(x: IntRange, y: IntRange, plane: Int? = null): Map<Int, Int> =
            read("data/game/world/npc_spawns.jsonc").filter {
                val at = it.getAsJsonObject("position")
                at["x"].asInt / 64 in x && at["y"].asInt / 64 in y && (plane == null || at["z"].asInt == plane)
            }.groupingBy { ImportedNpcs.idOf(it) }.eachCount()

        /**
         * The Old School numbers of all imported NPCs with a drop table.
         */
        private val loot: Set<Int> by lazy {
            read("data/game/def/npcs/drops.jsonc").filter { it.has("old_school_ids") }
                .flatMap { table -> table.getAsJsonArray("old_school_ids").map { it.asInt } }.toSet()
        }

        private fun newer(vararg counts: Pair<Int, Int>) = counts.associate { ImportedNpcs.npc(it.first) to it.second }
    }

    @Test
    fun iorwerthDungeonIsFull() {
        val expected = newer(2916 to 20, 7278 to 16, 7276 to 12, 8736 to 6, 9502 to 7, 9503 to 6, 9149 to 1) +
            mapOf(KURASK to 14, DARK_BEAST to 10)
        assertEquals(expected, count(33..34, 150..151))
    }

    @Test
    fun sanctuaryIsFull() {
        val people = (9400..9410).toList() + listOf(9459, 9473, 9509, 9510, 9824, 9460)
        val expected = newer(6762 to 3, 6795 to 3) + people.associate { ImportedNpcs.npc(it) to 1 } +
            mapOf(1633 to 13, 1635 to 8, 82 to 9, 83 to 4, 61 to 11, 47 to 6, 412 to 2)
        assertEquals(expected, count(58..60, 151..153))
    }

    @Test
    fun bossesWaitInTheirRooms() {
        assertEquals(newer(9049 to 1, 9052 to 1), count(47..47, 94..94))
        assertEquals(newer(9020 to 1), count(47..47, 95..95))
        assertEquals(newer(9432 to 1, 9434 to 1, 9437 to 1, 9440 to 1, 9443 to 1), count(60..60, 155..155, 3))
    }

    /**
     * Their fights do not exist yet, so nobody may get at them or their loot.
     */
    @Test
    fun bossesHaveNoFightAndNoLoot() {
        val bosses = listOf(9049, 9460, 9432)
        val fights = read("data/game/def/npcs/npc_combat.jsonc").mapNotNull { it["old_school_id"]?.asInt }
        for (boss in bosses) {
            assertFalse(boss in fights, "$boss")
            assertFalse(boss in loot, "$boss")
        }
    }

    @Test
    fun everyMonsterHasLoot() {
        for (monster in listOf(2916, 7278, 7276, 8736, 9502, 9503, 6762, 6795)) assertTrue(monster in loot, "$monster")
    }

    @Test
    fun killsCountForSlayerTasks() {
        val tasks = mapOf(8736 to SlayerTaskType.MOSS_GIANT, 7276 to SlayerTaskType.BLOODVELD, 7278 to SlayerTaskType.NECHRYAEL,
                          9502 to SlayerTaskType.ELF, 9503 to SlayerTaskType.ELF, 6762 to SlayerTaskType.PYREFIEND,
                          6795 to SlayerTaskType.PYREFIEND)
        for ((npc, task) in tasks) assertTrue(ImportedNpcs.npc(npc) in task.npcs, "$npc")
        assertTrue(KURASK in SlayerTaskType.KURASK.npcs)
        assertTrue(DARK_BEAST in SlayerTaskType.DARK_BEAST.npcs)
    }

    /**
     * Only the rooms of the bosses are multi combat in the Old School game.
     */
    @Test
    fun onlyBossRoomsAreMultiCombat() {
        assertTrue(MultiCombatAreaListener.inside(Position(3033, 6050, 0)))
        assertTrue(MultiCombatAreaListener.inside(Position(3872, 9951, 3)))
        assertFalse(MultiCombatAreaListener.inside(Position(3033, 6067, 0)), "before the barrier")
        assertFalse(MultiCombatAreaListener.inside(Position(2184, 9613, 0)), "the Iorwerth Dungeon")
        assertFalse(MultiCombatAreaListener.inside(Position(3863, 9777, 1)), "the Sisterhood Sanctuary")
    }

    @Test
    fun softClayNeedsAHighLevel() {
        assertEquals(70, Ore.SOFT_CLAY.level)
        assertEquals(1761, Ore.SOFT_CLAY.item)
        assertEquals(5.0, Ore.SOFT_CLAY.exp)
        assertEquals("Soft clay", Ore.SOFT_CLAY.typeName)
    }

    /**
     * [Ore] finds the rocks by this name and option.
     */
    @Test
    fun softClayRocksAreInTheMine() {
        TestCache.require377()
        val cache = Cache()
        cache.open()
        cache.runDecoders(null, MapDecoder())
        cache.waitForDecoders()
        val definitions = ImmutableList.builder<GameObjectDefinition>().also { ObjectDefinitionDecoder().decode(cache, it) }.build()
        val placed = cache.mapIndexTable.objectSet.filter { it.position.x / 64 == 35 && it.position.y / 64 == 151 }
        cache.close()
        val rocks = placed.map { definitions[it.objectId] }.filter { it.name == "Soft clay rocks" && "Mine" in it.actions }
        assertEquals(10, rocks.size)
    }
}
