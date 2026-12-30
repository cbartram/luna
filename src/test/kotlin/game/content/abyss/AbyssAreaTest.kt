package game.content.abyss

import com.google.gson.JsonParser
import engine.spawn.NewerMap
import game.content.fairyRings.FairyRingSite
import game.obj.crossings.ImportedObjects
import api.bot.webwalk.TestCache
import io.luna.game.model.Direction
import io.luna.game.model.Position
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path

/**
 * Checks the Abyss beside its passage to the nexus, and the Abyssal Area, on the map of the cache.
 *
 * @author cbartram
 */
class AbyssAreaTest {

    /** The tiles that a player walks to from [start]. */
    private fun reach(map: NewerMap, start: Position): Set<Position> {
        val seen = hashSetOf(start)
        val queue = ArrayDeque(listOf(start))
        while (queue.isNotEmpty() && seen.size < 10_000) {
            val at = queue.removeFirst()
            for (direction in Direction.ALL_EXCEPT_NONE) {
                if (map.canStep(at, direction)) {
                    val next = at.translate(1, direction)
                    if (seen.add(next)) queue.addLast(next)
                }
            }
        }
        return seen
    }

    @Test
    fun theAbyssKeepsItsWaysAndGetsThePassage() {
        TestCache.require377()
        val map = NewerMap(setOf(47 to 74, 47 to 75))
        for (id in AbyssRift.entries.map { it.id } + AbyssPassage.entries.map { it.id }) {
            assertTrue(map.placedObjects.any { it.id == id }, "object $id is gone")
        }
        assertTrue(map.isPlaced(ImportedObjects.number(27054), Position(3039, 4804)))
        val ring = reach(map, AbyssPassage.SOUTH.enter)
        assertTrue(Position(3039, 4805) in ring, "the passage is out of reach")
        assertEquals(emptyList<Position>(), ring.filterNot { it.y in 4804..4863 && it.x in 3008..3071 }.take(20), "the outer ring leaks")
        assertFalse(Position(3039, 4804) in ring, "the passage is walked through")
        for (passage in AbyssPassage.entries) assertTrue(passage.enter in ring, "$passage is out of reach")
        for (entry in Abyss.ENTRIES) assertTrue(entry in ring, "$entry is out of reach")
    }

    @Test
    fun theAbyssalAreaIsReachedFromItsRing() {
        TestCache.require377()
        val map = NewerMap(setOf(47 to 76))
        val ring = FairyRingSite.ALR.ring
        val floor = reach(map, ring)
        assertTrue(floor.all { it.x in 3008..3071 && it.y in 4865..4927 }, "the area leaks")
        val spawns = Files.newBufferedReader(Path.of("data/game/world/npc_spawns/d4_162_abyss.jsonc")).use {
            JsonParser.parseReader(it).asJsonArray.map { spawn ->
                val at = spawn.asJsonObject["position"].asJsonObject
                Position(at["x"].asInt, at["y"].asInt)
            }
        }
        assertEquals(39, spawns.size)
        assertEquals(emptyList<Position>(), spawns.filterNot { it in floor })
        assertTrue(Position(3059, 4874) in floor, "a bot cannot stand beside the ring")
        assertFalse(Position(3039, 4856) in floor)
    }
}
