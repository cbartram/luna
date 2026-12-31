package game.skill.slayer

import api.attr.Attr
import api.attr.getValue
import api.attr.setValue
import api.predef.*
import api.predef.ext.schedule
import game.combat.npcHooks.zygomite.Zygomites
import game.skill.slayer.Slayer.activeSlayerTask
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player

/**
 * Slayer reward points: what a finished task pays and what the points buy. Every purchase checks the account
 * again when it happens, so a dialogue that has gone stale spends nothing.
 *
 * @author cbartram
 */
object SlayerRewards {

    /**
     * The price of cancelling the current task.
     */
    const val CANCEL_COST = 30

    /**
     * How many tasks each master's block list holds.
     */
    const val BLOCK_SLOTS = 6

    /**
     * The task streak from which finished tasks pay points.
     */
    const val FIRST_PAID_TASK = 5

    /**
     * The price of one bundle of broad arrows.
     */
    const val BROAD_ARROW_COST = 35

    /**
     * The broad arrows in one bundle.
     */
    val BROAD_ARROWS = Item(4160, 250)

    /**
     * The points a player can spend.
     */
    var Player.slayerPoints: Int by Attr.int().persist("slayer_points")

    /**
     * Blocked assignments as `MASTER:TASK` names.
     */
    val Player.blockedSlayerTasks by Attr.list<String>().persist("blocked_slayer_tasks")

    /**
     * The names of the bought [SlayerUnlock] rewards.
     */
    private val Player.slayerUnlocks by Attr.list<String>().persist("slayer_unlocks")

    /**
     * The task put aside with the task storage reward.
     */
    var Player.storedSlayerTask: ActiveSlayerTask? by Attr.nullableObj(ActiveSlayerTask::class)
        .persist("stored_slayer_task")

    /**
     * The points for finishing a task from [master] as number [streak] in a row. Milestones multiply the usual
     * points, and only the highest one reached by [streak] counts.
     */
    fun pointsFor(master: SlayerMaster, streak: Int): Int {
        if (streak < FIRST_PAID_TASK) return 0
        val base = when (master) {
            SlayerMaster.TURAEL -> 0
            SlayerMaster.MAZCHNA -> 6
            SlayerMaster.VANNAKA -> 8
            SlayerMaster.CHAELDAR -> 10
            SlayerMaster.DURADEL -> 15
            SlayerMaster.KRYSTILIA -> 25
        }
        val multiplier = when {
            streak % 1000 == 0 -> 50
            streak % 250 == 0 -> 35
            streak % 100 == 0 -> 25
            streak % 50 == 0 -> 15
            streak % 10 == 0 -> 5
            else -> 1
        }
        return base * multiplier
    }

    /**
     * The price of blocking a task given by [master].
     */
    fun blockCost(master: SlayerMaster): Int = when (master) {
        SlayerMaster.TURAEL -> 40
        SlayerMaster.MAZCHNA -> 50
        SlayerMaster.VANNAKA -> 60
        SlayerMaster.CHAELDAR -> 70
        SlayerMaster.DURADEL, SlayerMaster.KRYSTILIA -> 100
    }

    private fun blockKey(master: SlayerMaster, task: SlayerTaskType) = "${master.name}:${task.name}"

    fun isBlocked(plr: Player, master: SlayerMaster, task: SlayerTaskType): Boolean =
        blockKey(master, task) in plr.blockedSlayerTasks

    /**
     * The blocked assignments, skipping entries that no longer name a master or a task.
     */
    fun blocks(plr: Player): List<Pair<SlayerMaster, SlayerTaskType>> = plr.blockedSlayerTasks.mapNotNull { key ->
        val master = SlayerMaster.entries.find { it.name == key.substringBefore(':') }
        val task = SlayerTaskType.entries.find { it.name == key.substringAfter(':') }
        if (master == null || task == null) null else master to task
    }

    /**
     * Whether [master]'s block list has no room left.
     */
    fun blockListFull(plr: Player, master: SlayerMaster): Boolean =
        blocks(plr).count { it.first == master } >= BLOCK_SLOTS

    private fun spend(plr: Player, cost: Int): Boolean {
        if (plr.slayerPoints < cost) return false
        plr.slayerPoints -= cost
        return true
    }

    /**
     * Cancels [task] for points, keeping the task streak.
     */
    fun cancel(plr: Player, task: ActiveSlayerTask): Boolean {
        if (plr.activeSlayerTask !== task || !spend(plr, CANCEL_COST)) return false
        plr.activeSlayerTask = null
        return true
    }

    /**
     * Cancels [task] and stops the master who gave it from assigning it again.
     */
    fun block(plr: Player, task: ActiveSlayerTask): Boolean {
        val master = task.assignee
        if (plr.activeSlayerTask !== task || isBlocked(plr, master, task.task) || blockListFull(plr, master) ||
            !spend(plr, blockCost(master))) return false
        plr.blockedSlayerTasks.add(blockKey(master, task.task))
        plr.activeSlayerTask = null
        return true
    }

    /**
     * Allows [master] to assign [task] again. The points paid for the block are not returned.
     */
    fun unblock(plr: Player, master: SlayerMaster, task: SlayerTaskType): Boolean =
        plr.blockedSlayerTasks.remove(blockKey(master, task))

    fun has(plr: Player, unlock: SlayerUnlock): Boolean = unlock.name in plr.slayerUnlocks

    fun buy(plr: Player, unlock: SlayerUnlock): Boolean {
        if (has(plr, unlock) || !spend(plr, unlock.cost)) return false
        plr.slayerUnlocks.add(unlock.name)
        return true
    }

    /**
     * The amount range of [task], made longer if the player has bought that.
     */
    fun amountFor(plr: Player, task: SlayerTask): IntRange =
        SlayerUnlock.entries.firstOrNull { task.type in it.tasks && has(plr, it) }?.amount ?: task.amount

    /**
     * Adds a bundle of broad arrows, only if all of it fits.
     */
    fun buyBroadArrows(plr: Player): Boolean {
        if (plr.slayerPoints < BROAD_ARROW_COST || !plr.inventory.addExactly(BROAD_ARROWS)) return false
        plr.slayerPoints -= BROAD_ARROW_COST
        return true
    }

    /**
     * Exchanges the current task and the stored task, either of which may be absent.
     */
    fun swapStoredTask(plr: Player): Boolean {
        if (!has(plr, SlayerUnlock.TASK_STORAGE)) return false
        val current = plr.activeSlayerTask
        val stored = plr.storedSlayerTask
        if (current == null && stored == null) return false
        plr.activeSlayerTask = stored
        plr.storedSlayerTask = current
        return true
    }

    /**
     * Sprays a weakened zygomite for a player who bought that, one tick from now so that the triggering hit has
     * landed. The spray itself checks reach, charges and the zygomite's health.
     */
    fun autoSpray(plr: Player, npc: Npc) {
        if (!has(plr, SlayerUnlock.SHROOM_SPRAYER) || Zygomites.carriedSpray(plr) == null) return
        world.schedule(1) {
            val index = plr.inventory.indexOfFirst { it != null && Zygomites.charges(it.id) > 0 }
            if (index >= 0) Zygomites.spray(plr, npc, index)
        }
    }
}
