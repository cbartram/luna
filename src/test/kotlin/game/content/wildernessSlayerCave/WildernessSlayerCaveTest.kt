package game.content.wildernessSlayerCave

import api.bot.script.InventoryProductionFixtures
import game.obj.crossings.ImportedObjects
import game.obj.entrances.Entrance
import game.skill.agility.shortcut.AgilityShortcut
import game.skill.slayer.SlayerTaskType
import game.skill.slayer.TaskOnlyAreas
import io.luna.game.model.Position
import io.luna.util.parser.impl.ImportedNpcs
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

/**
 * Checks the stairs, the crevices and the task only rule of the Wilderness Slayer Cave.
 *
 * @author cbartram
 */
class WildernessSlayerCaveTest {

    companion object {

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
        listOf(1615 to SlayerTaskType.ABYSSAL_DEMON, 1624 to SlayerTaskType.DUST_DEVIL, 1637 to SlayerTaskType.JELLY,
               ImportedNpcs.npc(7278) to SlayerTaskType.NECHRYAEL).forEach { (id, task) ->
            assertTrue(place.holds(id, cave), "npc $id")
            assertTrue(place.opens(id, task.npcs), "npc $id")
            assertFalse(place.opens(id, SlayerTaskType.ANKOU.npcs), "npc $id")
        }
        listOf(47, 49, 54, 82, 83, 84, 111, 941, ImportedNpcs.npc(2517)).forEach {
            assertFalse(place.holds(it, cave), "npc $it")
        }
    }
}
