package game.obj.entrances

import game.skill.slayer.SlayerTaskType
import game.skill.slayer.TaskOnlyAreas
import io.luna.game.model.Position
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The ways through the Brimhaven Dungeon that newer squares add, and the cave of the metal dragons for a Slayer task.
 * The object numbers need a cache with the imported dungeon.
 *
 * @author cbartram
 */
class BrimhavenDungeonTest {

    private val passages = BrimhavenDungeonAccess.passages.associateBy { it.key }

    private val hieve = TaskOnlyAreas.PLACES.first { it.guardian == "Hieve" }

    @Test
    fun everyNewPassageHasItsWayBack() {
        for ((there, back) in listOf("crevice_west" to "crevice_east", "west_island_in" to "west_island_out",
                                     "south_island_in" to "south_island_out", "vine_up" to "vine_down")) {
            assertEquals(passages.getValue(there).from, passages.getValue(back).to, there)
            assertEquals(passages.getValue(there).to, passages.getValue(back).from, there)
        }
    }

    @Test
    fun onlyTheStonesTowardsTheIslandAndTheVineNeedAgility() {
        assertEquals(56, passages.getValue("west_island_in").agility)
        assertEquals(56, passages.getValue("south_island_in").agility)
        assertEquals(87, passages.getValue("vine_up").agility)
        assertEquals(87, passages.getValue("vine_down").agility)
        listOf("crevice_west", "crevice_east", "west_island_out", "south_island_out").forEach {
            assertFalse(passages.getValue(it).needsAbility, it)
        }
    }

    @Test
    fun theNewCaveHoldsBackMetalDragonsAndNothingElse() {
        val inside = Position(2650, 9440)
        listOf(1590, 1591, 1592).forEach { assertTrue(hieve.holds(it, inside), "$it") }
        // The dragons of the old cave behind the crevice and the other monsters stay open.
        assertFalse(hieve.holds(1591, Position(2710, 9440)))
        assertFalse(hieve.holds(53, inside))
    }

    @Test
    fun bronzeDragonsOpenWithATaskForTheOtherMetalDragons() {
        val iron = SlayerTaskType.IRON_DRAGON.npcs
        assertTrue(hieve.opens(1591, iron))
        assertFalse(hieve.opens(1592, iron))
        assertTrue(hieve.opens(1590, iron))
        assertTrue(hieve.opens(1590, SlayerTaskType.STEEL_DRAGON.npcs))
        assertFalse(hieve.opens(1590, SlayerTaskType.BLACK_DRAGON.npcs))
    }
}
