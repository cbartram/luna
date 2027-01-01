package game.skill.slayer

import api.attr.Attr
import api.attr.getValue
import api.attr.setValue
import api.bot.isRealBot
import api.predef.*
import engine.bot.coordinator.skill.SlayerScriptFactory
import engine.bot.coordinator.skill.SlayerValue
import engine.controllers.WildernessLocatableController
import game.skill.slayer.SlayerRewards.slayerPoints
import io.luna.game.model.Position
import io.luna.game.model.def.NpcCombatDefinition
import io.luna.game.model.item.shop.ShopInterface
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.dialogue.DialogueQueueBuilder
import io.luna.game.model.mob.dialogue.Expression

/**
 * Holds important constants and utility functions related to the Slayer skill.
 *
 * @author lare96
 */
object Slayer {

    internal const val TURAEL_BOT_REPLACEMENT = "Yes, give me an easier assignment."

    /**
     * Drains the current combat levels when a player lacks required Slayer protection.
     * Attack, strength, ranged, and magic use [offensivePercent]; defence and prayer use [otherPercent].
     * Agility is included only when [drainAgility] is true. Each percentage is rounded down independently.
     * Call at attack launch after resolving damage protection, so draining prayer cannot change that hit's roll.
     */
    fun Player.drainCombatSkills(offensivePercent: Int, otherPercent: Int, drainAgility: Boolean = true) {
        attack.adjustLevel(-(attack.level * offensivePercent / 100))
        strength.adjustLevel(-(strength.level * offensivePercent / 100))
        ranged.adjustLevel(-(ranged.level * offensivePercent / 100))
        magic.adjustLevel(-(magic.level * offensivePercent / 100))
        defence.adjustLevel(-(defence.level * otherPercent / 100))
        prayer.adjustLevel(-(prayer.level * otherPercent / 100))
        if (drainAgility) {
            agility.adjustLevel(-(agility.level * otherPercent / 100))
        }
    }

    /**
     * The XP multiplier specifically for slayer.
     */
    private val XP_MULTIPLIER = 1.0

    /**
     * An attribute representing a player's active slayer task.
     */
    var Player.activeSlayerTask: ActiveSlayerTask? by Attr.nullableObj(ActiveSlayerTask::class)
        .persist("active_slayer_task")

    /**
     * An attribute representing a player's completed task count.
     */
    var Player.completedSlayerTasks: Int by Attr.int().persist("completed_slayer_tasks")

    /**
     * The tasks completed in a row for the Slayer master of the Wilderness, who counts them apart from the others.
     */
    var Player.completedWildernessTasks: Int by Attr.int().persist("completed_wilderness_slayer_tasks")

    /**
     * An attribute representing if tasks will be checked for difficulty before being assigned.
     */
    var Player.difficultyChecking: Boolean by Attr.boolean { true }.persist("slayer_difficulty_checking")

    /**
     * The task streak of [plr] that tasks from [master] count towards.
     */
    fun streak(plr: Player, master: SlayerMaster): Int =
        if (master.wilderness) plr.completedWildernessTasks else plr.completedSlayerTasks

    /**
     * Ends the task streak of [plr] that tasks from [master] count towards.
     */
    fun resetStreak(plr: Player, master: SlayerMaster) {
        if (master.wilderness) plr.completedWildernessTasks = 0 else plr.completedSlayerTasks = 0
    }

    /**
     * Whether a kill at [position] can count for a task from [master].
     */
    fun countsAt(master: SlayerMaster, position: Position): Boolean =
        !master.wilderness || WildernessLocatableController.levelAt(position) > 0

    /**
     * Decrement `1` from the remaining amount of tasks and adds XP for [npcId], which died at [position]. If the
     * remaining amount of monsters is equal or lower to `0`, the task will be completed.
     */
    fun record(plr: Player, npcId: Int, position: Position) {
        val activeTask = plr.activeSlayerTask
        val taskType = activeTask?.task
        if (taskType != null && taskType.npcs.contains(npcId) && countsAt(activeTask.assignee, position)) {
            addXp(plr, npcId)
            if (activeTask.decrement()) {
                completeTask(plr, activeTask.assignee)
            }
        }
    }

    /**
     * Performs the process of completing a slayer task for [plr], and resets the current task.
     */
    private fun completeTask(plr: Player, master: SlayerMaster) {
        val completed = if (master.wilderness) ++plr.completedWildernessTasks else ++plr.completedSlayerTasks
        val count = if (completed == 1) "1 task" else "$completed tasks"
        val points = SlayerRewards.pointsFor(master, completed)
        if (points > 0) {
            plr.slayerPoints += points
            plr.sendMessage("You've completed $count in a row and received $points points.")
            plr.sendMessage("You now have ${numF(plr.slayerPoints)} points; return to a Slayer master.")
        } else {
            plr.sendMessage("You've completed $count in a row; return to a Slayer master.")
        }
        plr.activeSlayerTask = null
    }

    /**
     * Gives [plr] the slayer experience for killing an NPC with ID [npcId].
     */
    private fun addXp(plr: Player, npcId: Int) {
        val addXp = NpcCombatDefinition.ALL.get(npcId)
            .map { it.hitpoints * XP_MULTIPLIER }
            .orElse(0.0)
        if (addXp > 0.0) {
            plr.slayer.addExperience(addXp)
        }
    }

    /**
     * Assigns an **eligible** task to [plr] from [master], possibly `null`. Blocked tasks are never chosen.
     */
    fun assignTask(plr: Player, master: SlayerMaster): ActiveSlayerTask? = assignTask(plr, master) { true }

    private fun assignTask(plr: Player, master: SlayerMaster,
                           accepts: (SlayerTaskType) -> Boolean): ActiveSlayerTask? {
        val taskList = master.tasks.filter {
            plr.slayer.level >= it.type.level && it.type.hasAccess(plr) &&
                !SlayerRewards.isBlocked(plr, master, it.type) &&
                (master.wilderness || !plr.difficultyChecking || it.type.difficulty(plr)) && accepts(it.type)
        }
        if (taskList.isEmpty()) {
            return null
        }
        var totalWeight = 0
        val ranges = ArrayList<Pair<SlayerTask, IntRange>>()
        for (task in taskList) {
            ranges += Pair(task, totalWeight until totalWeight + task.weight)
            totalWeight += task.weight
        }
        val selected = rand().nextInt(totalWeight)
        val task = ranges.find { it.second.contains(selected) }?.first
        return if (task == null) null else ActiveSlayerTask(task.type, master, SlayerRewards.amountFor(plr, task).random())
    }

    /**
     * Applies Turael's replacement after dialogue confirmation. The old assignment and streak
     * survive an unavailable replacement or a change to the task while the dialogue was open.
     */
    internal fun replaceBotAssignment(bot: Bot, task: ActiveSlayerTask, remaining: Int,
                                       accepts: (SlayerTaskType) -> Boolean): ActiveSlayerTask? {
        if (bot.activeSlayerTask !== task || task.remaining != remaining ||
            !SlayerScriptFactory.shouldReplaceAtTurael(bot, task)) return null
        val replacement = assignTask(bot, SlayerMaster.TURAEL, accepts) ?: return null
        bot.activeSlayerTask = replacement
        if (task.task.hasAccess(bot)) resetStreak(bot, task.assignee)
        return replacement
    }

    /**
     * Opens the slayer equipment shop.
     */
    fun openShop(plr: Player) {
        plr.overlays.open(ShopInterface(world, "Slayer Equipment"))
    }

    /**
     * Opens the main dialogue for the "Talk-to" option on slayer masters.
     */
    fun openDialogue(plr: Player, master: SlayerMaster) {
        val greeting = if (master.wilderness) "Yeah? What do you want?" else "'Ello, and what are you after then?"
        plr.newDialogue().npc(master.id, Expression.DEFAULT, greeting)
            .options("I need another assignment.", { openAssignmentDialogue(it, master) },
                     "Have you anything to trade?", { openShopDialogue(it, master) },
                     "About my Slayer reward points.", { SlayerRewardDialogues.open(it, master) },
                     "Let's talk about the difficulty of my assignments.", { openDifficultyDialogue(it, master) },
                     "Err... Nothing...", { it.newDialogue().player("Err... Nothing...").open() }).open()
    }

    /**
     * Opens the task assignment portion of the dialogue for [plr] from the perspective of [master].
     */
    fun openAssignmentDialogue(plr: Player, master: SlayerMaster) {
        val dialogue = plr.newDialogue().player("I need another assignment.")
        if (!master.canTeach(plr.combatLevel, plr.slayer.level)) {
            val best = SlayerMaster.bestEligibleMaster(plr.combatLevel, plr.slayer.level)
            dialogue.npc(master.id,
                         Expression.SAD,
                         "Sorry, but you're not strong enough to be taught by",
                         "me. Your best trainer would be ${npcDef(best.id).name}",
                         "${best.location}.")
                .open()
            return
        }

        fun showAssignment(last: DialogueQueueBuilder, selectedTask: ActiveSlayerTask?) {
            if (selectedTask == null) {
                last.npc(master.id, Expression.DEFAULT, "Sorry, I can't find any task to assign...").open()
            } else {
                if (master.wilderness) {
                    last.npc(master.id, Expression.DEFAULT, "My tasks have to be done in the Wilderness. Only kills",
                             "inside the Wilderness will count.")
                }
                last.npc(master.id,
                           Expression.DEFAULT,
                           "Excellent, you're doing great.",
                           "Your new task is to kill ${selectedTask.remaining} ${selectedTask.task.plural}.")
                    .options("Got any tips for me?",
                             {
                                 it.newDialogue().player("Got any tips for me?")
                                     .npc(master.id, Expression.DEFAULT, *selectedTask.task.tipFor(it).toTypedArray())
                                     .player("Great, thanks!").open()
                             },
                             "Okay, great!",
                             {
                                 it.newDialogue().player("Okay, great!")
                                     .npc(master.id, Expression.DEFAULT,
                                          "Good luck! Don't forget to come back when you",
                                          "need a new assignment.")
                                     .open()
                             })
                    .open()
            }
        }

        fun assignTaskDialogue(last: DialogueQueueBuilder) {
            val selectedTask = if (plr.isRealBot()) {
                // A bot is not given a task it would likely die doing, except in the Wilderness.
                val judge = if (master.wilderness) null else SlayerValue.appraise(plr)
                fun survives(type: SlayerTaskType) = judge?.task(type)?.safe != false
                assignTask(plr, master) { type ->
                    SlayerScriptFactory.hasReadyCamp(plr, type, wilderness = master.wilderness) && survives(type)
                } ?: assignTask(plr, master) { type ->
                    SlayerScriptFactory.canPrepareAssignment(plr, type, master.wilderness) && survives(type)
                }
            } else assignTask(plr, master)
            if (selectedTask != null) plr.activeSlayerTask = selectedTask
            showAssignment(last, selectedTask)
        }

        val assignment = plr.activeSlayerTask
        if (assignment == null) {
            val nextMaster = SlayerMaster.nextEligibleMaster(master, plr.combatLevel, plr.slayer.level)
            if (nextMaster != null) {
                val nextMasterName = npcDef(nextMaster.id).name
                dialogue.npc(master.id,
                             Expression.DEFAULT,
                             "You're actually very strong, are you sure you",
                             "don't want $nextMasterName to assign you a task?")
                    .options("No that's okay, I'll take a task from you.",
                             {
                                 it.newDialogue().player("No that's okay, I'll take a task from you.")
                                     .then { assignTaskDialogue(plr.newDialogue()) }.open()
                             },
                             "Oh okay then, I'll go talk to $nextMasterName.",
                             {
                                 it.newDialogue().player("Oh okay then, I'll go talk to $nextMasterName.").open()
                             })
                    .open()
            } else {
                // No slayer task.
                assignTaskDialogue(dialogue)
            }
        } else {
            val activeTask = assignment.task
            val remaining = assignment.remaining
            val hasAccess = activeTask.hasAccess(plr)
            if (master == SlayerMaster.TURAEL && plr.isRealBot() &&
                SlayerScriptFactory.shouldReplaceAtTurael(plr, assignment)) {
                val consequence = if (hasAccess) "Replacing it will reset your task streak."
                                  else "You can keep your task streak."
                dialogue.npc(master.id, Expression.DEFAULT,
                    "I can give you an easier assignment.", consequence)
                    .options(TURAEL_BOT_REPLACEMENT, {
                        val judge = SlayerValue.appraise(plr)
                        val replacement = replaceBotAssignment(plr, assignment, remaining) { type ->
                            type != assignment.task && SlayerScriptFactory.hasReadyCamp(plr, type) &&
                                judge.task(type)?.safe != false
                        }
                        showAssignment(plr.newDialogue(), replacement)
                    }, "No, thanks.", { it.overlays.closeWindows() })
                    .open()
            } else if (hasAccess && master == SlayerMaster.TURAEL && (assignment.assignee.wilderness ||
                    !master.types.contains(activeTask) || SlayerRewards.isBlocked(plr, master, activeTask))) {
                dialogue.npc(master.id,
                             Expression.DEFAULT,
                             "You're still hunting ${activeTask.plural}, with $remaining to go.")
                    .npc(master.id,
                         Expression.DEFAULT,
                         "Although, it's not an assignment that I'd normally",
                         "give... I guess I could give you a new assignment, if",
                         "you'd like.")
                    .npc(master.id,
                         Expression.DEFAULT,
                         "If you do get a new one, you will reset your task",
                         "streak of ${numF(streak(plr, assignment.assignee))}. Is that okay?")
                    .options("Yes, please.", {
                        plr.activeSlayerTask = null
                        resetStreak(plr, assignment.assignee)
                        it.overlays.closeWindows()
                    },
                             "No, thanks.", { it.overlays.closeWindows() })
                    .open()
            } else if (!hasAccess || plr.slayer.level < activeTask.level ||
                !assignment.assignee.wilderness && !activeTask.difficulty(plr)) {
                dialogue.npc(master.id,
                             Expression.DEFAULT,
                             "You're still hunting ${activeTask.plural}, with $remaining to go.")
                    .npc(master.id,
                         Expression.DEFAULT,
                         "I don't think that's a suitable task for you.",
                         "Shall I cancel it? This will not wipe your task streaks.")
                    .options("Yes, please cancel it.", {
                        it.newDialogue().player("Yes, please cancel it.")
                            .npc(master.id, Expression.DEFAULT, "Alright, consider the task cancelled.",
                                 "You can now get a new assignment when you want one.")
                            .then { player ->
                                if (player.activeSlayerTask === assignment) player.activeSlayerTask = null
                            }.open()
                    },
                             "No, thanks, I want to try doing it.", { it.overlays.closeWindows() }).open()
            } else {
                dialogue.npc(master.id,
                             Expression.DEFAULT,
                             "You're still hunting ${activeTask.plural}, you have $remaining to go.",
                             "Come back when you've finished your task.")
                    .open()
            }
        }
    }

    /**
     * Opens the shop portion of the dialogue for [plr] from the perspective of [master].
     */
    private fun openShopDialogue(plr: Player, master: SlayerMaster) {
        plr.newDialogue().player("Have you anything to trade?")
            .npc(master.id, Expression.DEFAULT, "I have a wide variety of Slayer equipment for sale.")
            .then { openShop(plr) }.open()
    }

    /**
     * Opens the difficulty selection portion of the dialogue for [plr] from the perspective of [master].
     */
    private fun openDifficultyDialogue(plr: Player, master: SlayerMaster) {
        val dialogue = plr.newDialogue().player("Let's talk about the difficulty of my assignments.")
        if (!plr.difficultyChecking) {
            dialogue.npc(master.id, Expression.DEFAULT, "The Slayer Masters may currently assign you any",
                         "task in our lists, regardless of your combat level.")
                .options("That's fine - I can handle any task.", {
                    it.newDialogue().player("That's fine - I can handle any task.")
                        .npc(master.id, Expression.DEFAULT, "That's the spirit.").open()
                },
                         "In future, please don't give anything too tough.", {
                             it.newDialogue()
                                 .player("In future, please don't give anything too tough.")
                                 .npc(master.id,
                                      Expression.DEFAULT,
                                      "Okay, from now on, all the Slayer Masters will take",
                                      "your combat level into account when choosing tasks",
                                      "for you, so you shouldn't get anything too hard.")
                                 .then { plr.difficultyChecking = true }.open()
                         }).open()
        } else {
            dialogue.npc(master.id,
                         Expression.DEFAULT,
                         "The Slayer Masters will take your combat level into",
                         "account when choosing tasks for you, so you shouldn't",
                         "get anything too hard.")
                .options("That's fine - I don't want anything too tough.", {
                    it.newDialogue().player("That's fine - I don't want anything too tough.")
                        .npc(master.id, Expression.DEFAULT, "Okay, we'll keep checking your combat level.").open()
                },
                         "Stop checking my combat level - I can take anything!", {
                             it.newDialogue().player("Stop checking my combat level - I can take anything!")
                                 .npc(master.id,
                                      Expression.DEFAULT,
                                      "Okay, from now on, all the Slayer Masters will",
                                      "assign you anything from their lists, regardless",
                                      "of your combat level.")
                                 .then { plr.difficultyChecking = false }.open()
                         }).open()
        }
    }
}
