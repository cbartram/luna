package game.content.wildernessSlayerCave

import api.bot.script.InventoryProductionFixtures
import game.obj.crossings.ImportedObjects
import game.obj.entrances.Entrance
import game.skill.agility.shortcut.AgilityShortcut
import game.skill.slayer.SlayerTaskType
import game.skill.slayer.TaskOnlyAreas
import io.luna.game.model.Position
import io.luna.util.parser.AreaFiles
import io.luna.util.parser.impl.ImportedNpcs
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import java.nio.file.Path

/**
 * Checks the stairs, the crevices and the task only rule of the Wilderness Slayer Cave.
 *
 * @author cbartram
 */
class WildernessSlayerCaveTest {

    companion object {

        private const val FILE = "d3_156_wilderness_slayer_cave.jsonc"
        private const val RAT = 47

        @JvmStatic
        @BeforeAll
        fun setUp() = InventoryProductionFixtures.initialize()
    }

    @Test
    fun bothStairsLeadThereAndBack() {
        listOf(Triple(40388, Position(3259, 3664), Position(3385, 10052)),
               Triple(40390, Position(3293, 3746), Position(3406, 10145)),
               Triple(40389, Position(3384, 10050), Position(3259, 3663)),
               Triple(40391, Position(3405, 10146), Position(3293, 3749))).forEach { (id, at, to) ->
            val entrance = Entrance.forObject(ImportedObjects.number(id), at)!!
            assertEquals(to, entrance.landing.from(at), "object $id")
        }
    }

    @Test
    fun crevicesNeedSeventySevenAgility() {
        val crevices = AgilityShortcut.values().filter { it.name.startsWith("SLAYER_CAVE_") }
        assertEquals(4, crevices.size)
        assertTrue(crevices.all { it.level == 77 })
    }

    @Test
    fun onlyFourKindsAreTaskOnly() {
        val place = TaskOnlyAreas.PLACES.first { it.guardian == "Peeve" }
        val cave = Position(3400, 10100)
        listOf(11239 to SlayerTaskType.ABYSSAL_DEMON, 11238 to SlayerTaskType.DUST_DEVIL, 11241 to SlayerTaskType.JELLY,
               11240 to SlayerTaskType.NECHRYAEL).forEach { (number, task) ->
            val id = ImportedNpcs.npc(number)
            assertTrue(place.holds(id, cave), "npc $id")
            assertTrue(place.opens(id, task.npcs), "npc $id")
            assertFalse(place.opens(id, SlayerTaskType.ANKOU.npcs), "npc $id")
        }
        (listOf(6605) + (7861..7880)).map { ImportedNpcs.npc(it) }.plus(47).forEach {
            assertFalse(place.holds(it, cave), "npc $it")
        }
    }

    @Test
    fun theMonstersOfTheCaveHaveFightsAndDropsOfTheirOwn() {
        val fights = AreaFiles.read(Path.of("data/game/def/npcs/npc_combat/$FILE")).map { it.asJsonObject["old_school_id"].asInt }
        val drops = AreaFiles.read(Path.of("data/game/def/npcs/drops/$FILE"))
            .flatMap { table -> table.asJsonObject.getAsJsonArray("old_school_ids").map { it.asInt } }
        val spawns = AreaFiles.read(Path.of("data/game/world/npc_spawns/$FILE")).map { it.asJsonObject }
            .filter { it["id"]?.asInt != RAT }.map { it["old_school_id"].asInt }
        assertEquals(fights.toSet(), drops.toSet())
        assertTrue(fights.containsAll(spawns), "${spawns - fights.toSet()}")
        assertEquals(1, spawns.count { it == 6605 })
    }
}
