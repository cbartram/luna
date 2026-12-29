package game.obj.entrances

import api.bot.script.InventoryProductionFixtures
import engine.spawn.NewerMap
import io.luna.game.model.Position
import io.luna.game.model.collision.CollisionFlag
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

/**
 * Checks the gates of the lairs of Obor and Bryophyta and what stands inside of them.
 *
 * @author cbartram
 */
class GiantLairsTest {

    companion object {

        @JvmStatic
        @BeforeAll
        fun setUp() = InventoryProductionFixtures.initialize()
    }

    private val map by lazy { NewerMap(setOf(48 to 153, 49 to 154, 50 to 155)) }

    private fun options(name: String, position: Position): List<String> {
        val found = map.placedObjects.filter { it.position == position && it.def().name == name }
        assertEquals(1, found.size, "one $name on $position")
        return found.single().def().actions.filter { it != null && it != "null" && it != "hidden" }
    }

    private fun free(tile: Position): Boolean {
        val solid = CollisionFlag.LOC or CollisionFlag.GROUND_DECOR or CollisionFlag.BLOCK_WALK
        return map.flags(tile.x, tile.y, tile.z) and solid == 0
    }

    @Test
    fun theGatesStandOnTheMap() {
        for (tile in listOf(Position(3095, 9832), Position(3095, 9833), Position(3174, 9901))) {
            assertEquals(listOf("Open"), options("Gate", tile))
        }
    }

    @Test
    fun whoLeavesALairArrivesOnOpenFloor() {
        assertTrue(free(Position(3095, 9832)))
        assertTrue(free(Position(3174, 9900)))
    }

    @Test
    fun theChestsAndTheAxeHaveNoOptions() {
        assertEquals(emptyList<String>(), options("Chest", Position(3085, 9797)))
        assertEquals(emptyList<String>(), options("Chest", Position(3229, 9934)))
        assertEquals(emptyList<String>(), options("Logs", Position(3228, 9932)))
    }
}
