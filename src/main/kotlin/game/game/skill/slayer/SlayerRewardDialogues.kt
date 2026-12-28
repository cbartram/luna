package game.skill.slayer

import api.predef.*
import game.skill.slayer.Slayer.activeSlayerTask
import game.skill.slayer.Slayer.completedSlayerTasks
import game.skill.slayer.SlayerRewards.slayerPoints
import game.skill.slayer.SlayerRewards.storedSlayerTask
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.dialogue.DialogueQueueBuilder.DialogueOption
import io.luna.game.model.mob.dialogue.Expression
import java.util.function.Consumer

/**
 * The reward menu of the Slayer masters.
 *
 * @author cbartram
 */
object SlayerRewardDialogues {

    /**
     * How many entries of a longer list one options box shows, leaving room for "More" and "Never mind".
     */
    private const val PAGE_SIZE = 3

    private fun option(name: String, action: (Player) -> Unit) = DialogueOption(name, Consumer(action))

    private val neverMind = option("Never mind.") { it.overlays.closeWindows() }

    private fun say(plr: Player, master: SlayerMaster, vararg text: String) {
        plr.newDialogue().npc(master.id, Expression.DEFAULT, *text).open()
    }

    /**
     * Shows one page of [entries], wrapping around to the first page after the last.
     */
    private fun list(plr: Player, entries: List<DialogueOption>, page: Int = 0) {
        val options = entries.drop(page * PAGE_SIZE).take(PAGE_SIZE).toMutableList()
        if (entries.size > PAGE_SIZE) {
            val next = if ((page + 1) * PAGE_SIZE < entries.size) page + 1 else 0
            options += option("More...") { list(it, entries, next) }
        }
        options += neverMind
        plr.newDialogue().options(options).open()
    }

    private fun confirm(plr: Player, master: SlayerMaster, question: String, action: (Player) -> Unit) {
        plr.newDialogue().npc(master.id, Expression.DEFAULT, question)
            .options("Yes.", { action(it) }, "No.", { it.overlays.closeWindows() })
            .open()
    }

    /**
     * Opens the reward menu at [master].
     */
    fun open(plr: Player, master: SlayerMaster) {
        plr.newDialogue()
            .npc(master.id, Expression.DEFAULT,
                 "You have ${numF(plr.slayerPoints)} Slayer reward points,",
                 "and ${numF(plr.completedSlayerTasks)} tasks done in a row.")
            .options("My current task.", { openTask(it, master) },
                     "My blocked tasks.", { openBlocks(it, master) },
                     "Unlocks and extensions.", { openUnlocks(it, master) },
                     "Broad arrows (250 for ${SlayerRewards.BROAD_ARROW_COST} points).", { buyArrows(it, master) },
                     "Never mind.", { it.overlays.closeWindows() })
            .open()
    }

    private fun notEnough(plr: Player, master: SlayerMaster, cost: Int) =
        say(plr, master, "You need $cost Slayer reward points for that, and you have ${plr.slayerPoints}.")

    private fun openTask(plr: Player, master: SlayerMaster) {
        val task = plr.activeSlayerTask
        val stored = plr.storedSlayerTask
        val canStore = SlayerRewards.has(plr, SlayerUnlock.TASK_STORAGE)
        val options = ArrayList<DialogueOption>()
        if (task != null) {
            options += option("Cancel it (${SlayerRewards.CANCEL_COST} points).") { cancel(it, master, task) }
            options += option("Block it (${SlayerRewards.blockCost(task.assignee)} points).") {
                block(it, master, task)
            }
        }
        if (canStore && (task != null || stored != null)) {
            val name = when {
                stored == null -> "Store it."
                task == null -> "Take back my stored ${stored.task.plural} task."
                else -> "Swap it for my stored ${stored.task.plural} task."
            }
            options += option(name) { player ->
                if (player.activeSlayerTask === task && player.storedSlayerTask === stored &&
                    SlayerRewards.swapStoredTask(player)) {
                    say(player, master, "Done.")
                }
            }
        }
        if (options.isEmpty()) {
            say(plr, master, "You don't have a task at the moment.")
            return
        }
        options += neverMind
        val status = if (task == null) "You don't have a task at the moment."
        else "You're hunting ${task.task.plural}, with ${task.remaining} to go."
        plr.newDialogue().npc(master.id, Expression.DEFAULT, status).options(options).open()
    }

    private fun cancel(plr: Player, master: SlayerMaster, task: ActiveSlayerTask) {
        if (plr.slayerPoints < SlayerRewards.CANCEL_COST) {
            notEnough(plr, master, SlayerRewards.CANCEL_COST)
            return
        }
        confirm(plr, master, "Cancel your ${task.task.plural} task for ${SlayerRewards.CANCEL_COST} points?") {
            if (SlayerRewards.cancel(it, task)) {
                say(it, master, "Alright, your task is cancelled. Your streak is safe.")
            }
        }
    }

    private fun block(plr: Player, master: SlayerMaster, task: ActiveSlayerTask) {
        val assigner = task.assignee
        val name = npcDef(assigner.id).name
        val cost = SlayerRewards.blockCost(assigner)
        when {
            SlayerRewards.isBlocked(plr, assigner, task.task) ->
                say(plr, master, "$name already has that one on your block list.")

            SlayerRewards.blockListFull(plr, assigner) ->
                say(plr, master, "Your block list with $name is full. Unblock something first.")

            plr.slayerPoints < cost -> notEnough(plr, master, cost)
            else -> confirm(plr, master,
                            "Stop $name from assigning ${task.task.plural} for $cost points? This cancels your task.") {
                if (SlayerRewards.block(it, task)) {
                    say(it, master, "Consider them blocked.")
                }
            }
        }
    }

    private fun openBlocks(plr: Player, master: SlayerMaster) {
        val blocks = SlayerRewards.blocks(plr)
        if (blocks.isEmpty()) {
            say(plr, master, "You haven't blocked any tasks. Each of us keeps a list",
                "of ${SlayerRewards.BLOCK_SLOTS} for you.")
            return
        }
        list(plr, blocks.map { (assigner, task) ->
            option("Unblock ${task.plural} (${npcDef(assigner.id).name}).") { player ->
                confirm(player, master, "Allow ${task.plural} again? You won't get your points back.") {
                    if (SlayerRewards.unblock(it, assigner, task)) {
                        say(it, master, "Done. You may be assigned them again.")
                    }
                }
            }
        })
    }

    private fun openUnlocks(plr: Player, master: SlayerMaster) {
        val unlocks = SlayerUnlock.entries.filterNot { SlayerRewards.has(plr, it) }
        if (unlocks.isEmpty()) {
            say(plr, master, "You've learned everything I can teach you.")
            return
        }
        list(plr, unlocks.map { unlock ->
            option("${unlock.label} (${unlock.cost}).") { buy(it, master, unlock) }
        })
    }

    private fun buy(plr: Player, master: SlayerMaster, unlock: SlayerUnlock) {
        if (plr.slayerPoints < unlock.cost) {
            notEnough(plr, master, unlock.cost)
            return
        }
        val question = when (unlock) {
            SlayerUnlock.TASK_STORAGE -> "Put one task aside to do later, for ${unlock.cost} points?"
            SlayerUnlock.SHROOM_SPRAYER ->
                "Spray weakened zygomites next to you without having to think, for ${unlock.cost} points?"

            else -> "${unlock.label}, ${unlock.amount?.first} to ${unlock.amount?.last} kills, " +
                    "for ${unlock.cost} points? This is permanent."
        }
        confirm(plr, master, question) {
            if (SlayerRewards.buy(it, unlock)) {
                say(it, master, "It's yours.")
            }
        }
    }

    private fun buyArrows(plr: Player, master: SlayerMaster) {
        when {
            plr.slayerPoints < SlayerRewards.BROAD_ARROW_COST ->
                notEnough(plr, master, SlayerRewards.BROAD_ARROW_COST)

            SlayerRewards.buyBroadArrows(plr) -> say(plr, master, "Here are your arrows.")
            else -> say(plr, master, "You don't have room for those.")
        }
    }
}
