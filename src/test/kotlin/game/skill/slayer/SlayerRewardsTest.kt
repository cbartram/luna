package game.skill.slayer

import api.attr.Attr
import api.predef.*
import api.bot.script.InventoryProductionFixtures
import com.google.gson.reflect.TypeToken
import game.skill.slayer.Slayer.activeSlayerTask
import game.skill.slayer.Slayer.completedSlayerTasks
import game.skill.slayer.SlayerRewards.blockedSlayerTasks
import game.skill.slayer.SlayerRewards.slayerPoints
import game.skill.slayer.SlayerRewards.storedSlayerTask
import io.luna.game.model.Position
import io.luna.game.model.item.Item
import io.luna.game.model.mob.attr.AttributeMap
import io.luna.game.model.mob.bot.Bot
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`

/**
 * Checks Slayer reward points: what tasks pay, and cancelling, blocking, unlocking, storing and buying.
 *
 * @author cbartram
 */
class SlayerRewardsTest {
    companion object {
        @JvmStatic @BeforeAll fun fixtures() = InventoryProductionFixtures.initialize()
    }

    private fun player(points: Int = 0): Bot {
        val plr = InventoryProductionFixtures.bot()
        `when`(plr.combatLevel).thenReturn(126)
        `when`(plr.slayer.level).thenReturn(99)
        plr.slayerPoints = points
        return plr
    }

    private fun task(plr: Bot, master: SlayerMaster = SlayerMaster.MAZCHNA,
                     type: SlayerTaskType = SlayerTaskType.COW, amount: Int = 20): ActiveSlayerTask {
        val task = ActiveSlayerTask(type, master, amount)
        plr.activeSlayerTask = task
        return task
    }

    @Test fun nothingIsPaidBeforeTheFifthTaskOrByTurael() {
        for (streak in 1..4) assertEquals(0, SlayerRewards.pointsFor(SlayerMaster.DURADEL, streak))
        assertEquals(15, SlayerRewards.pointsFor(SlayerMaster.DURADEL, 5))
        for (streak in listOf(5, 10, 1000)) assertEquals(0, SlayerRewards.pointsFor(SlayerMaster.TURAEL, streak))
    }

    @Test fun onlyTheHighestMilestoneCounts() {
        val expected = mapOf(9 to 6, 10 to 30, 50 to 90, 100 to 150, 200 to 150, 250 to 210, 500 to 210,
                             1000 to 300)
        expected.forEach { (streak, points) ->
            assertEquals(points, SlayerRewards.pointsFor(SlayerMaster.MAZCHNA, streak), "task $streak")
        }
        assertEquals(40, SlayerRewards.pointsFor(SlayerMaster.VANNAKA, 10))
        assertEquals(150, SlayerRewards.pointsFor(SlayerMaster.CHAELDAR, 50))
    }

    @Test fun theLastKillPaysTheAssigningMaster() {
        val plr = player(points = 7)
        plr.completedSlayerTasks = 9
        task(plr, amount = 1)
        Slayer.record(plr, 81, Position(3200, 3280))
        assertNull(plr.activeSlayerTask)
        assertEquals(10, plr.completedSlayerTasks)
        assertEquals(37, plr.slayerPoints)
    }

    @Test fun cancellingCostsPointsAndKeepsTheStreak() {
        val plr = player(points = 29)
        plr.completedSlayerTasks = 8
        val task = task(plr)
        assertFalse(SlayerRewards.cancel(plr, task))
        assertSame(task, plr.activeSlayerTask)
        assertEquals(29, plr.slayerPoints)

        plr.slayerPoints = 31
        assertTrue(SlayerRewards.cancel(plr, task))
        assertNull(plr.activeSlayerTask)
        assertEquals(1, plr.slayerPoints)
        assertEquals(8, plr.completedSlayerTasks)
    }

    @Test fun aStaleTaskIsNeitherCancelledNorBlocked() {
        val plr = player(points = 500)
        val old = task(plr)
        task(plr)
        assertFalse(SlayerRewards.cancel(plr, old))
        assertFalse(SlayerRewards.block(plr, old))
        assertEquals(500, plr.slayerPoints)
    }

    @Test fun aBlockStopsOnlyThatMasterAssigningTheTask() {
        val plr = player(points = 100)
        assertTrue(SlayerRewards.block(plr, task(plr, SlayerMaster.TURAEL)))
        assertEquals(60, plr.slayerPoints)
        assertNull(plr.activeSlayerTask)
        assertTrue(SlayerRewards.isBlocked(plr, SlayerMaster.TURAEL, SlayerTaskType.COW))
        assertFalse(SlayerRewards.isBlocked(plr, SlayerMaster.MAZCHNA, SlayerTaskType.COW))
        repeat(300) {
            val next = Slayer.assignTask(plr, SlayerMaster.TURAEL)
            assertNotNull(next)
            assertFalse(next!!.task == SlayerTaskType.COW)
        }

        assertTrue(SlayerRewards.unblock(plr, SlayerMaster.TURAEL, SlayerTaskType.COW))
        assertFalse(SlayerRewards.isBlocked(plr, SlayerMaster.TURAEL, SlayerTaskType.COW))
        assertFalse(SlayerRewards.unblock(plr, SlayerMaster.TURAEL, SlayerTaskType.COW))
        assertEquals(60, plr.slayerPoints)
    }

    @Test fun aBlockListHoldsSixTasksForEachMaster() {
        val plr = player(points = 1000)
        val types = SlayerMaster.TURAEL.types.take(SlayerRewards.BLOCK_SLOTS + 1)
        for (type in types.take(SlayerRewards.BLOCK_SLOTS)) {
            assertTrue(SlayerRewards.block(plr, task(plr, SlayerMaster.TURAEL, type)))
        }
        val last = task(plr, SlayerMaster.TURAEL, types.last())
        assertFalse(SlayerRewards.block(plr, last))
        assertEquals(1000 - 6 * 40, plr.slayerPoints)
        assertSame(last, plr.activeSlayerTask)
        assertTrue(SlayerRewards.block(plr, task(plr, SlayerMaster.MAZCHNA)))
    }

    @Test fun aBoughtExtensionLengthensItsTasksOnce() {
        val plr = player(points = 150)
        val darkBeasts = SlayerTask(SlayerTaskType.DARK_BEAST, 10..20, 1)
        assertEquals(10..20, SlayerRewards.amountFor(plr, darkBeasts))
        assertTrue(SlayerRewards.buy(plr, SlayerUnlock.MORE_DARKNESS))
        assertFalse(SlayerRewards.buy(plr, SlayerUnlock.MORE_DARKNESS))
        assertEquals(50, plr.slayerPoints)
        assertEquals(110..135, SlayerRewards.amountFor(plr, darkBeasts))
        assertFalse(SlayerRewards.buy(plr, SlayerUnlock.TASK_STORAGE))
        assertEquals(50, plr.slayerPoints)
    }

    @Test fun broadArrowsAreOnlyPaidForWhenTheyFit() {
        val plr = player(points = 70)
        repeat(28) { InventoryProductionFixtures.inventory(plr, Item(4162)) }
        assertFalse(SlayerRewards.buyBroadArrows(plr))
        assertEquals(70, plr.slayerPoints)

        plr.inventory.remove(Item(4162))
        assertTrue(SlayerRewards.buyBroadArrows(plr))
        assertTrue(SlayerRewards.buyBroadArrows(plr))
        assertEquals(500, plr.inventory.computeAmountForId(4160))
        assertEquals(0, plr.slayerPoints)
        assertFalse(SlayerRewards.buyBroadArrows(plr))
    }

    @Test fun aStoredTaskComesBackAsItWas() {
        val plr = player(points = 500)
        val first = task(plr)
        assertFalse(SlayerRewards.swapStoredTask(plr))
        assertTrue(SlayerRewards.buy(plr, SlayerUnlock.TASK_STORAGE))
        assertTrue(SlayerRewards.swapStoredTask(plr))
        assertNull(plr.activeSlayerTask)
        assertSame(first, plr.storedSlayerTask)

        val second = task(plr, SlayerMaster.DURADEL, SlayerTaskType.DARK_BEAST)
        assertTrue(SlayerRewards.swapStoredTask(plr))
        assertSame(first, plr.activeSlayerTask)
        assertSame(second, plr.storedSlayerTask)
    }

    @Test fun rewardsAreSaved() {
        val plr = player(points = 1000)
        SlayerRewards.buy(plr, SlayerUnlock.TASK_STORAGE)
        SlayerRewards.block(plr, task(plr))
        task(plr, amount = 12)
        SlayerRewards.swapStoredTask(plr)

        val json = Attr.gson().toJson(plr.attributes().save())
        val loaded = AttributeMap()
        loaded.load(Attr.gson().fromJson(json, object : TypeToken<LinkedHashMap<String, Any>>() {}.type))
        `when`(plr.attributes()).thenReturn(loaded)

        assertEquals(450, plr.slayerPoints)
        assertEquals(listOf("MAZCHNA:COW"), plr.blockedSlayerTasks)
        assertTrue(SlayerRewards.has(plr, SlayerUnlock.TASK_STORAGE))
        assertEquals(12, plr.storedSlayerTask?.remaining)
        assertNull(plr.activeSlayerTask)
    }
}
