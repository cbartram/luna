package game.skill.slayer

import api.bot.script.InventoryProductionFixtures
import engine.controllers.WildernessLocatableController
import engine.dungeon.DungeonCheck
import game.skill.slayer.Slayer.activeSlayerTask
import game.skill.slayer.Slayer.completedSlayerTasks
import game.skill.slayer.Slayer.completedWildernessTasks
import game.skill.slayer.SlayerRewards.slayerPoints
import io.luna.game.model.Position
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

/**
 * Checks the tasks, the streak and the points of the Slayer master of the Wilderness.
 *
 * @author cbartram
 */
class KrystiliaTest {

    companion object {

        private val IN_THE_CAVES = Position(3216, 10128)
        private val IN_VARROCK = Position(3210, 3424)

        @JvmStatic
        @BeforeAll
        fun setUp() = InventoryProductionFixtures.initialize()
    }

    private fun ork() = SlayerTaskType.REVENANT.npcs.elementAt(7)

    @Test
    fun onlySheAssignsRevenants() {
        assertEquals(listOf(SlayerMaster.KRYSTILIA),
                     SlayerMaster.entries.filter { SlayerTaskType.REVENANT in it.types })
        assertEquals(11, SlayerTaskType.REVENANT.npcs.size)
    }

    @Test
    fun everyTaskHasMonstersInTheWilderness() {
        val wild = DungeonCheck.npcSpawns().filter { WildernessLocatableController.levelAt(it.position) > 0 }
            .map { it.id }.toSet()
        for (type in SlayerMaster.KRYSTILIA.types) {
            assertTrue(type.npcs.any { it in wild }, "$type")
        }
    }

    @Test
    fun onlyKillsInTheWildernessCount() {
        val plr = InventoryProductionFixtures.bot()
        plr.activeSlayerTask = ActiveSlayerTask(SlayerTaskType.REVENANT, SlayerMaster.KRYSTILIA, 10)
        Slayer.record(plr, ork(), IN_VARROCK)
        assertEquals(10, plr.activeSlayerTask?.remaining)
        Slayer.record(plr, ork(), IN_THE_CAVES)
        assertEquals(9, plr.activeSlayerTask?.remaining)
    }

    @Test
    fun theOtherMastersCountKillsAnywhere() {
        for (position in listOf(IN_VARROCK, IN_THE_CAVES)) {
            assertTrue(Slayer.countsAt(SlayerMaster.VANNAKA, position))
        }
    }

    @Test
    fun sheKeepsAStreakOfHerOwn() {
        val plr = InventoryProductionFixtures.bot()
        plr.completedSlayerTasks = 3
        plr.completedWildernessTasks = 4
        plr.activeSlayerTask = ActiveSlayerTask(SlayerTaskType.REVENANT, SlayerMaster.KRYSTILIA, 1)
        Slayer.record(plr, ork(), IN_THE_CAVES)
        assertNull(plr.activeSlayerTask)
        assertEquals(5, plr.completedWildernessTasks)
        assertEquals(3, plr.completedSlayerTasks)
        assertEquals(25, plr.slayerPoints)

        Slayer.resetStreak(plr, SlayerMaster.KRYSTILIA)
        assertEquals(0, Slayer.streak(plr, SlayerMaster.KRYSTILIA))
        assertEquals(3, Slayer.streak(plr, SlayerMaster.DURADEL))
    }

    @Test
    fun herMilestonesPayMore() {
        assertEquals(listOf(0, 25, 125, 375, 625, 875, 1250),
                     listOf(4, 5, 10, 50, 100, 250, 1000).map { SlayerRewards.pointsFor(SlayerMaster.KRYSTILIA, it) })
    }

    @Test
    fun beginnersAreSentToTheOtherMasters() {
        assertFalse(SlayerMaster.KRYSTILIA.canTeach(126, 1))
        assertTrue(SlayerMaster.KRYSTILIA.canTeach(3, 2))
        assertEquals(SlayerMaster.TURAEL, SlayerMaster.bestEligibleMaster(3, 2))
        assertEquals(SlayerMaster.DURADEL, SlayerMaster.bestEligibleMaster(126, 99))
    }
}
