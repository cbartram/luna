package api.bot.webwalk

import api.bot.webwalk.generate.SubzoneEntranceSpec
import api.bot.webwalk.generate.WebWalkCrossingGenerator
import api.bot.webwalk.generate.WebWalkDoorGenerator
import api.bot.webwalk.walk.crossing.SubzoneEntranceCrossing
import game.content.waterbirth.Waterbirth
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Checks that bots find the way down from the central room of the Waterbirth Island Dungeon, which is the only one to
 * the Dagannoth Kings.
 *
 * @author cbartram
 */
class WaterbirthLadderTest {

    @Test
    fun theIronLadderLeadsDownFromTheCentralRoom() {
        TestCache.require377()
        val generated = WebWalkCrossingGenerator.generate(WebWalkDoorGenerator.loadMap(),
            listOf(SubzoneEntranceSpec.WATERBIRTH))
        assertTrue(generated.report.skipped.isEmpty(), generated.report.skipped.joinToString("\n"))
        val ladder = generated.obstacles.single()
        assertEquals(SubzoneEntranceCrossing.ID, ladder.handler)
        assertEquals(Waterbirth.IRON_LADDER, ladder.objectId)
        assertEquals(Waterbirth.LADDER, ladder.pos)
        assertEquals(Waterbirth.LADDER_ROOM, ladder.from)
        assertEquals(Waterbirth.SUBLEVEL, ladder.to)
        assertEquals(false, ladder.bidirectional)
        assertTrue(SubzoneEntranceSpec.WATERBIRTH in SubzoneEntranceSpec.ALL)
    }
}
