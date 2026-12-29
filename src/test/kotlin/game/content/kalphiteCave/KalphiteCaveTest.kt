package game.content.kalphiteCave

import api.bot.script.InventoryProductionFixtures
import game.obj.crossings.ImportedObjects
import game.obj.entrances.Entrance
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
 * Checks the ways into and out of the Kalphite Cave, the ropes of the Kalphite Lair, and the cave's task only rule.
 *
 * @author cbartram
 */
class KalphiteCaveTest {

    companion object {

        @JvmStatic
        @BeforeAll
        fun setUp() = InventoryProductionFixtures.initialize()
    }

    @Test
    fun caveMouthAndCreviceLeadThereAndBack() {
        val mouth = Entrance.forObject(ImportedObjects.number(30180), Position(3319, 3121))!!
        val crevice = Entrance.forObject(ImportedObjects.number(26712), Position(3306, 9497))!!
        assertEquals(Entrance.KALPHITE_CAVE_IN, mouth)
        assertEquals(Entrance.KALPHITE_CAVE_OUT, crevice)
        assertEquals(Position(3305, 9497), mouth.landing.from(Position(3321, 3122)))
        assertEquals(Position(3321, 3122), crevice.landing.from(Position(3305, 9497)))
    }

    @Test
    fun theRopeIntoTheLairLandsBesideTheRopeOut() {
        val rope = Entrance.forObject(3828, Position(3227, 3108))!!
        assertEquals(Position(3484, 9510, 2), rope.landing.from(Position(3226, 3108)))
    }

    @Test
    fun onlyTheCaveIsTaskOnly() {
        val place = TaskOnlyAreas.PLACES.first { it.guardian == "Buggie" }
        val cave = Position(3300, 9500)
        listOf(1153, 1154, 1155, 1161).forEach {
            assertTrue(place.holds(it, cave), "npc $it")
            assertTrue(place.opens(it, SlayerTaskType.KALPHITE.npcs), "npc $it")
            assertFalse(place.opens(it, SlayerTaskType.ANKOU.npcs), "npc $it")
            assertFalse(place.holds(it, Position(3466, 9482, 2)), "npc $it in the lair")
        }
        assertFalse(TaskOnlyAreas.PLACES.any { it.holds(1158, Position(3490, 9495)) })
        assertTrue(ImportedNpcs.npc(491) > 0)
    }
}
