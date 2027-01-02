package game.obj.entrances

import api.bot.script.InventoryProductionFixtures
import engine.spawn.NewerMap
import game.content.obor.OborLair
import io.luna.game.model.Position
import io.luna.game.model.collision.CollisionFlag
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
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

    private fun slots(name: String, position: Position): Pair<String?, String?> {
        val actions = map.placedObjects.single { it.position == position && it.def().name == name }.def().actions
        return actions[0] to actions[2]
    }

    private fun free(tile: Position): Boolean {
        val solid = CollisionFlag.LOC or CollisionFlag.GROUND_DECOR or CollisionFlag.BLOCK_WALK
        return map.flags(tile.x, tile.y, tile.z) and solid == 0
    }

    @Test
    fun theGatesStandOnTheMap() {
        for (tile in listOf(Position(3095, 9832), Position(3095, 9833))) {
            assertEquals(listOf("Open"), options("Gate", tile))
        }
        assertEquals(listOf("Open", "Check-Count"), options("Gate", Position(3174, 9901)))
    }

    @Test
    fun theWaysOutOfTheLairsKeepTheOptionsThatTheScriptBinds() {
        for (tile in listOf(Position(3091, 9815), Position(3092, 9815))) {
            assertEquals("Open" to "Quick-exit", slots("Gate", tile))
        }
        assertEquals("Clamber" to "Quick-exit", slots("Rock Pile", Position(3212, 9937)))
    }

    @Test
    fun whoLeavesALairArrivesOnOpenFloor() {
        assertTrue(free(Position(3095, 9832)))
        assertTrue(free(Position(3174, 9900)))
    }

    @Test
    fun everyTileOfTheLairOfOborIsOnOpenFloor() {
        val giant = (0..1).flatMap { x -> (0..1).map { y -> OborLair.spawn.translate(x, y) } }
        val rocks = (3091..3092).flatMap { x -> listOf(Position(x, OborLair.TOP), Position(x, OborLair.BOTTOM)) }
        for (tile in giant + rocks + OborLair.arrival + OborLair.outside) {
            assertTrue(free(tile), "$tile")
        }
        assertTrue(OborLair.isSafe(OborLair.arrival))
        assertFalse(OborLair.isSafe(OborLair.spawn))
        // The rocks are the only way between the ledge and the pit.
        assertTrue((3080..3103).none { x -> x !in 3091..3092 && free(Position(x, 9805)) })
    }

    @Test
    fun theChestAndTheRocksOfOborCanBeUsed() {
        assertEquals(listOf("Open"), options("Chest", Position(3085, 9797)))
        assertEquals(listOf("Climb"), options("Rocks", Position(3091, 9805)))
    }

    @Test
    fun theChestAndTheAxeOfBryophytaCanBeUsed() {
        assertEquals(listOf("Open"), options("Chest", Position(3229, 9934)))
        assertEquals(listOf("Take-axe"), options("Logs", Position(3228, 9932)))
    }
}
