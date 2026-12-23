package api.bot.webwalk

import api.bot.webwalk.generate.PaterdomusCrossingSpec
import api.bot.webwalk.generate.WebWalkCrossingGenerator
import api.bot.webwalk.generate.WebWalkDoorGenerator
import api.bot.webwalk.model.EdgeType
import api.bot.webwalk.model.Requirements
import api.bot.webwalk.plan.BotConditions
import api.bot.webwalk.walk.crossing.ConditionalDoorCrossing
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/**
 * Checks that the Paterdomus temple doors generate usable native crossings. The members fence on the way there is an
 * ordinary gate of the imported map, which [ObstacleGenerationDriftTest] covers.
 *
 * The door placements come from the 377 cache in `data/game/cache`. CI requires it. Local runs skip this check if the
 * cache is incomplete.
 *
 * @author lare96
 */
class PaterdomusGateTest {

    @Test
    fun templeDoorsGenerateEdgesAtEveryCachedPlacement() {
        val templeIds = setOf(3489, 3490)

        TestCache.require377()
        val table = WebWalkDoorGenerator.loadMap()
        val placements = table.objectSet.filter { it.objectId in templeIds }
        assertEquals(templeIds, placements.map { it.objectId }.toSet())
        val temple = WebWalkCrossingGenerator.generate(table, listOf(PaterdomusCrossingSpec.TEMPLE_DOORS))
        assertTrue(temple.report.skipped.isEmpty(), temple.report.skipped.joinToString("\n"))
        val crossings = temple.obstacles
        assertEquals(placements.size, crossings.size)
        for (placement in placements) {
            val crossing = crossings.single { it.objectId == placement.objectId && it.pos == placement.position }
            assertEquals(EdgeType.CROSSING, crossing.type)
            assertEquals(ConditionalDoorCrossing.ID, crossing.handler)
            assertEquals(Requirements(flags = setOf(BotConditions.PATERDOMUS_TEMPLE_ENTRY)), crossing.requirements)
            assertEquals(Requirements.NONE, crossing.reverseRequirements)
            assertEquals(placement.position.z, crossing.from.z)
            assertEquals(crossing.from.z, crossing.to.z)
            assertEquals(1, crossing.from.computeLongestDistance(crossing.to))
            assertTrue(crossing.from.x == crossing.to.x || crossing.from.y == crossing.to.y)
        }
    }
}
