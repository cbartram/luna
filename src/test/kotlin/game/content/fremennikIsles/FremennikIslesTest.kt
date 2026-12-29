package game.content.fremennikIsles

import api.bot.webwalk.TestCache
import api.bot.zone.SubZone
import api.bot.zone.Zone
import engine.spawn.NewerMap
import game.content.nativeTravel.NativeVoyages.Route
import game.obj.crossings.AreaCrossing
import io.luna.game.model.Direction
import io.luna.game.model.Position
import io.luna.util.GsonUtils
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Path

/**
 * Checks that the boats of Maria and Mord Gunnars land on the islands, that everybody and everything there can be reached
 * on foot from both docks, and that only the frayed bridge asks for a skill.
 *
 * @author cbartram
 */
class FremennikIslesTest {

    /**
     * A spawn of the area file.
     */
    private data class Spawn(val id: Int?, val old_school_id: Int?, val position: Position)

    /**
     * The surface with every door of the towns open.
     */
    private val map by lazy {
        val doors = NewerMap(SQUARES).placedObjects.mapNotNull { it.def() }
            .filter { it.name.lowercase() in setOf("door", "large door", "gate") && "Open" in it.actions }.map { it.id() }
        NewerMap(SQUARES, doors.toSet())
    }

    private val bridges = AreaCrossing.values().filter { it.name.startsWith("NEITIZNOT") || it.name.startsWith("ICE_TROLL") }

    private val spawns by lazy {
        GsonUtils.readAsType(Path.of("data/game/world/npc_spawns/d2_187_fremennik_isles.jsonc"), Array<Spawn>::class.java)
    }

    /**
     * All that a player reaches from [start] on foot and by [crossings].
     */
    private fun reachable(start: Position, crossings: List<AreaCrossing>): Set<Position> {
        val lanes = crossings.flatMap { it.lanes }.flatMap { listOf(it.outside to it.inside, it.inside to it.outside) }
        val seen = hashSetOf(start)
        val open = ArrayDeque(listOf(start))
        while (open.isNotEmpty()) {
            val from = open.removeFirst()
            val steps = Direction.NESW.filter { map.canStep(from, it) }.map { from.translate(1, it) }
            for (next in steps + lanes.filter { it.first == from }.map { it.second }) {
                if (next.x in 2304..2431 && next.y in 3712..3903 && seen.add(next)) open.add(next)
            }
        }
        return seen
    }

    @Test
    fun theBoatsLandOnTheDocksBesideTheirCrew() {
        TestCache.require377()
        val journeys = listOf(Route.TO_NEITIZNOT to Route.FROM_NEITIZNOT, Route.TO_JATIZSO to Route.FROM_JATIZSO)
        for ((there, back) in journeys) {
            assertEquals(there.departure, back.destination)
            assertEquals(there.destination, back.departure)
            for (route in listOf(there, back)) {
                assertTrue(spawns.any { it.position == route.departure }, "nobody waits at ${route.departure}")
                assertTrue(Direction.NESW.any { map.canStep(route.destination, it) }, "${route.destination} is shut in")
            }
        }
    }

    @Test
    fun bothDocksLeadToEverybody() {
        TestCache.require377()
        val fromNeitiznot = reachable(Route.TO_NEITIZNOT.destination, bridges)
        val fromJatizso = reachable(Route.TO_JATIZSO.destination, bridges)
        assertEquals(fromNeitiznot, fromJatizso)
        val people = spawns.filter { it.id == null && it.position.x < 2500 && it.position.y < 6400 && it.position.z == 0 }
        assertEquals(emptyList<Spawn>(), people.filterNot { it.position in fromNeitiznot })
        val banks = Zone.FREMENNIK_ISLES.bankAnchors
        assertEquals(emptyList<Position>(), banks.filterNot { bank ->
            bank in fromNeitiznot || Direction.NESW.any { bank.translate(1, it) in fromNeitiznot }
        })
        assertTrue(SubZone.NEITIZNOT_YAKS.inside in fromNeitiznot)
        assertEquals(6, people.count { it.old_school_id == YAK && it.position in SubZone.NEITIZNOT_YAKS.area })
    }

    @Test
    fun theSeaStaysShut() {
        TestCache.require377()
        val ground = reachable(Route.TO_NEITIZNOT.destination, bridges)
        assertEquals(emptyList<Position>(), ground.filter { map.isWater(it.x, it.y, it.z) })
    }

    @Test
    fun onlyTheFrayedBridgeLeadsToTheRuniteRock() {
        TestCache.require377()
        val lane = AreaCrossing.RUNITE_BRIDGE.lanes.single()
        assertTrue(lane.inside !in reachable(Route.TO_NEITIZNOT.destination, bridges))
        val withBridge = reachable(Route.TO_NEITIZNOT.destination, bridges + AreaCrossing.RUNITE_BRIDGE)
        assertTrue(lane.outside in withBridge && lane.inside in withBridge)
    }

    private companion object {

        const val YAK = 5816

        /**
         * The islands, the pier south of Neitiznot and the dock of Rellekka.
         */
        val SQUARES = setOf(36 to 58, 36 to 59, 37 to 59, 36 to 60, 37 to 60, 41 to 57)
    }
}
