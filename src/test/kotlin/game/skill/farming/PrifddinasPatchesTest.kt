package game.skill.farming

import api.bot.webwalk.TestCache
import api.bot.zone.SubZone
import engine.spawn.NewerMap
import game.skill.farming.AddedPatches.Scenery
import game.skill.farming.allotment.AllotmentPatchLocation
import game.skill.farming.flower.FlowerPatchLocation
import io.luna.game.model.Direction
import io.luna.game.model.Position
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Checks the patches of Prifddinas on the real map: that their scenery is where [AddedPatches] expects it, and that
 * players and bots can walk up to them.
 *
 * @author cbartram
 */
class PrifddinasPatchesTest {

    private val map by lazy {
        TestCache.require377()
        NewerMap(setOf(34 to 51, 35 to 51, 34 to 52, 35 to 52))
    }

    private val sites = AddedPatches.SITES.filter {
        it.location is AllotmentPatchLocation || it.location is FlowerPatchLocation
    }

    private val walkable by lazy {
        val start = SubZone.PRIFDDINAS_CENTRE.inside
        val seen = hashSetOf(start)
        val queue = ArrayDeque(listOf(start))
        while (queue.isNotEmpty()) {
            val at = queue.removeFirst()
            for (direction in Direction.NESW) {
                val next = at.translate(1, direction)
                if (next.x in 2240..2290 && next.y in 3320..3370 && map.canStep(at, direction) && seen.add(next)) {
                    queue.add(next)
                }
            }
        }
        seen
    }

    @Test
    fun theSceneryOfThePatchesIsOnTheMap() {
        assertEquals(3, sites.size)
        val missing = sites.flatMap { it.scenery }.filterNot { map.isPlaced(it.id, it.position) }
        assertEquals(emptyList<Scenery>(), missing)
        for (site in sites) {
            assertTrue(site.scenery.any { it.position == site.location.position }, site.location.key)
            assertEquals(site.scenery.size, site.scenery.distinct().size, site.location.key)
        }
    }

    @Test
    fun theFarmIsReachedFromTheMiddleOfTheCity() {
        val farm = SubZone.PRIFDDINAS_FARM
        assertTrue(farm.inside in walkable)
        for (site in sites) {
            assertTrue(site.scenery.all { it.position in farm.area }, site.location.key)
            val beside = site.scenery.flatMap { piece -> Direction.NESW.map { piece.position.translate(1, it) } }
            assertTrue(beside.any { it in walkable }, site.location.key)
        }
    }
}
