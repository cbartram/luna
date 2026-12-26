package game.obj.entrances

import api.bot.script.InventoryProductionFixtures
import game.obj.crossings.AreaCrossing
import io.luna.game.model.Position
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

/**
 * Checks where the entrances of the dungeons below Prifddinas and Slepe lead.
 *
 * @author cbartram
 */
class PrifddinasDungeonsTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun load() = InventoryProductionFixtures.initialize()
    }

    @Test
    fun dungeonsLieBelowTheirEntrance() {
        for ((down, up) in listOf(Entrance.IORWERTH_DUNGEON_IN to Entrance.IORWERTH_DUNGEON_OUT,
                                  Entrance.TRAHAEARN_MINE_IN to Entrance.TRAHAEARN_MINE_OUT)) {
            val below = down.landing.from(Position(0, 0))
            val above = up.landing.from(Position(0, 0))
            assertTrue(Position(below.x, below.y - 6400).isWithinDistance(above, 64), "$down")
        }
    }

    @Test
    fun barrierLeadsToZalcano() {
        for (lane in AreaCrossing.ZALCANO_BARRIER.lanes) {
            assertFalse(ZalcanoPrison.AREA.contains(lane.outside))
            assertTrue(ZalcanoPrison.AREA.contains(lane.inside))
        }
        assertFalse(ZalcanoPrison.AREA.contains(Entrance.ZALCANO_PRISON_IN.landing.from(Position(0, 0))))
    }

    @Test
    fun peekingCountsPlayers() {
        assertEquals("You peek through the barrier. Nobody is inside.", ZalcanoPrison.peekMessage(0))
        assertEquals("You peek through the barrier and see 1 adventurer inside.", ZalcanoPrison.peekMessage(1))
        assertEquals("You peek through the barrier and see 2 adventurers inside.", ZalcanoPrison.peekMessage(2))
    }
}
