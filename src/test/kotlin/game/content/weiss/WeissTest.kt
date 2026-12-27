package game.content.weiss

import api.bot.webwalk.TestCache
import engine.spawn.NewerMap
import game.obj.crossings.AreaCrossing
import game.obj.crossings.WeissBoat
import io.luna.game.model.Direction
import io.luna.game.model.Position
import io.luna.util.GsonUtils
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.nio.file.Path

/**
 * Checks that players get from Larry's boat into Weiss and back, and that the people of the village can be reached.
 *
 * @author cbartram
 */
class WeissTest {

    /**
     * A spawn of the area file.
     */
    private data class Spawn(val id: Int?, val position: Position)

    private val map by lazy { NewerMap(setOf(42 to 58, 44 to 61, 45 to 61)) }

    private val crossings = AreaCrossing.values().filter { it.name.startsWith("WEISS") }.flatMap { it.lanes }

    /**
     * All that a player reaches from [start] on foot and by the crossings of Weiss.
     */
    private fun reachable(start: Position): Set<Position> {
        val seen = hashSetOf(start)
        val open = ArrayDeque(listOf(start))
        while (open.isNotEmpty()) {
            val from = open.removeFirst()
            val steps = Direction.NESW.filter { map.canStep(from, it) }.map { from.translate(1, it) }
            val lanes = crossings.flatMap { listOf(it.outside to it.inside, it.inside to it.outside) }
                .filter { it.first == from }.map { it.second }
            for (next in steps + lanes) {
                if (next.x in 2816..2943 && next.y in 3904..3967 && seen.add(next)) open.add(next)
            }
        }
        return seen
    }

    @Test
    fun theWayFromTheBoatLeadsThroughTheWholeVillage() {
        TestCache.require377()
        val ground = reachable(WeissBoat.WEISS_LANDING)
        val ends = crossings.flatMap { listOf(it.outside, it.inside) }
        assertEquals(emptyList<Position>(), ends.filterNot { it in ground })
        // Those with an Old School number are Larry, the trolls and the snowy knights. The wolves stand in a pen.
        val spawns = GsonUtils.readAsType(Path.of("data/game/world/npc_spawns/w3_111_weiss.jsonc"), Array<Spawn>::class.java)
        val people = spawns.filter { it.id == null && it.position.y >= WeissBoat.WEISS_LANDING.y - 64 }.map { it.position }
        assertEquals(emptyList<Position>(), people.filterNot { it in ground })
    }

    @Test
    fun theSeaStaysShut() {
        TestCache.require377()
        val ground = reachable(WeissBoat.WEISS_LANDING)
        assertEquals(emptyList<Position>(), ground.filter { map.isWater(it.x, it.y, it.z) })
    }
}
