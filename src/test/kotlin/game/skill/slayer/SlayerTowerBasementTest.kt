package game.skill.slayer

import api.bot.zone.SubZone
import engine.obj.SpecialLadder
import game.content.darkness.DarkArea
import game.content.dwarfMulticannon.DwarfMulticannon
import io.luna.game.model.Position
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Checks the task only rule and the ways of the basement of the Slayer Tower.
 *
 * @author cbartram
 */
class SlayerTowerBasementTest {

    /** A tile of the basement for each of its monsters. */
    private val monsters = mapOf(1618 to SlayerTaskType.BLOODVELD, 1619 to SlayerTaskType.BLOODVELD,
                                 1610 to SlayerTaskType.GARGOYLE, 1613 to SlayerTaskType.NECHRYAEL,
                                 1615 to SlayerTaskType.ABYSSAL_DEMON)

    @Test
    fun onlyTheTaskOpensTheMonstersOfTheBasement() {
        for ((id, task) in monsters) {
            val tile = Position(3427, 9950, 3)
            val place = TaskOnlyAreas.PLACES.first { it.holds(id, tile) }
            assertEquals("Raulyn", place.guardian)
            assertTrue(place.opens(id, task.npcs))
            assertTrue(!place.opens(id, SlayerTaskType.DUST_DEVIL.npcs))
        }
    }

    @Test
    fun theFloorsOfTheTowerStayOpen() {
        for ((id, _) in monsters) {
            for (level in 0..2) {
                assertTrue(TaskOnlyAreas.PLACES.none { it.holds(id, Position(3427, 3550, level)) })
            }
        }
    }

    @Test
    fun noBotZoneReachesIntoTheBasement() {
        for (x in 3392..3455) {
            for (y in 9920..9983) {
                assertTrue(SubZone.entries.none { Position(x, y, 3) in it.area }) { "a zone holds $x, $y" }
            }
        }
    }

    @Test
    fun theLadderLeadsToTheBasementAndBack() {
        assertEquals(Position(3412, 9932, 3), SpecialLadder.forPosition(Position(3417, 3535))?.destination)
        assertEquals(Position(3417, 3536), SpecialLadder.forPosition(Position(3412, 9931, 3))?.destination)
    }

    @Test
    fun noCannonCanBeSetUpInTheBasement() {
        assertNotNull(DwarfMulticannon.checkSetUp(Position(3427, 9950, 3)))
    }

    @Test
    fun noCannonCanBeSetUpOnAnyFloorOfTheTower() {
        val refusal = "A strange magical force won't let you set up a cannon here."
        for (level in 0..2) {
            assertEquals(refusal, DwarfMulticannon.checkSetUp(Position(3427, 3550, level)))
        }
    }

    @Test
    fun theBasementIsDimButNotTooDarkToFight() {
        val area = DarkArea.forPosition(Position(3427, 9950, 3))
        assertEquals(DarkArea.SLAYER_TOWER_BASEMENT, area)
        assertTrue(area!!.darkness < DarkArea.PITCH_DARK)
        assertNull(DarkArea.forPosition(Position(3427, 3550, 0)))
    }
}
