package game.content.rellekkaHunter

import api.bot.webwalk.TestCache
import api.bot.zone.SubZone
import engine.spawn.NewerMap
import game.content.fairyRings.FairyRingSite
import io.luna.game.model.Direction
import io.luna.game.model.Position
import io.luna.util.GsonUtils
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Path

/**
 * Checks the ground of the Rellekka Hunter area: that players can walk to it and over both of its levels, and that
 * its sea stays shut.
 *
 * @author cbartram
 */
class RellekkaHunterTest {

    /**
     * A spawn of the area file.
     */
    private data class Spawn(val position: Position)

    private val map by lazy { NewerMap(setOf(42 to 57, 42 to 58, 42 to 59)) }

    /**
     * The landings of the two flights of steps.
     */
    private val lowerSteps = listOf(Position(2715, 3798), Position(2726, 3801))
    private val upperSteps = listOf(Position(2715, 3802, 1), Position(2726, 3805, 1))

    private fun reachable(start: Position): Set<Position> {
        val seen = hashSetOf(start)
        val open = ArrayDeque(listOf(start))
        while (open.isNotEmpty()) {
            val from = open.removeFirst()
            for (direction in Direction.NESW) {
                if (!map.canStep(from, direction)) continue
                val next = from.translate(1, direction)
                if (next.x in 2688..2751 && next.y in 3648..3839 && seen.add(next)) open.add(next)
            }
        }
        return seen
    }

    @Test
    fun theLandIsReachedFromTheKeldagrimEntrance() {
        TestCache.require377()
        val ground = reachable(Position(2730, 3713))
        val places = lowerSteps + SubZone.RELLEKKA_HUNTER.inside + FairyRingSite.DKS.ring.translate(0, -1) + // A ring cannot be walked onto
                Position(2712, 3732) // The dig tile of a clue scroll
        assertEquals(emptyList<Position>(), places.filterNot { it in ground })
        assertEquals(emptyList<Position>(), ground.filter { map.isWater(it.x, it.y, it.z) })
    }

    @Test
    fun theStepsLeadToAllOfTheUpperLevel() {
        TestCache.require377()
        val upper = reachable(upperSteps.first())
        assertTrue(upperSteps.last() in upper)
        val ground = reachable(Position(2730, 3713))
        val spawns = GsonUtils.readAsType(Path.of("data/game/world/npc_spawns/w3_109_rellekka_hunter.jsonc"),
                                          Array<Spawn>::class.java)
        val cutOff = spawns.map { it.position }.filterNot { it in ground || it in upper }
        assertEquals(emptyList<Position>(), cutOff)
    }
}
