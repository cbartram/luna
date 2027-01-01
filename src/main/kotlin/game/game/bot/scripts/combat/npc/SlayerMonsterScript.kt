package game.bot.scripts.combat.npc

import api.bot.script.DynamicBotScript
import api.bot.zone.SubZone
import com.google.common.collect.HashMultimap
import engine.bot.coordinator.skill.SlayerScriptFactory
import engine.bot.economy.BotProductionMetrics.SlayerStage
import engine.bot.gear.BotGearPurpose
import game.bot.scripts.NpcCombatScript
import game.skill.slayer.SlayerTaskType
import io.luna.game.model.mob.bot.Bot
import kotlin.time.Duration

/**
 * Buys what a bot lacks to hunt a Slayer monster and then queues the hunt, without a task. It is not saved, so a bot
 * that logs out while shopping makes a new choice when it returns. The hunt itself is saved.
 *
 * @property hunt What to hunt, and where.
 * @author cbartram
 */
internal class SlayerMonsterScript(bot: Bot, val hunt: Hunt, private val duration: Duration,
                                   private val training: Boolean) : DynamicBotScript(bot) {

    /** A Slayer monster, a place of it and the combat discipline to use there. */
    data class Hunt(val monster: SlayerTaskType, val zone: SubZone, val names: Set<String>,
                    val purpose: BotGearPurpose)

    override suspend fun run(): Boolean {
        val loadout = if (SlayerKit.prepare(bot, hunt.monster))
            SlayerKit.ownedLoadout(bot, hunt.purpose, hunt.monster, nativeRules = true) else null
        if (loadout == null) {
            // The errands get what is missing before the next try.
            bot.log("Not hunting ${hunt.monster}: no ${hunt.purpose} outfit for it, missing " +
                "${SlayerKit.missing(bot, hunt.monster)}.")
            SlayerScriptFactory.delayRetry(bot, SlayerStage.MISSING_KIT)
            return true
        }
        val names = HashMultimap.create<SubZone, String>()
        names.putAll(hunt.zone, hunt.names)
        bot.log("Hunting ${hunt.monster} at ${hunt.zone} without a task.")
        bot.scriptStack.softPushHead(NpcCombatScript(bot, duration, mutableListOf(hunt.zone), names, hunt.purpose,
            loadout.spell?.spell, monsterRequirement = hunt.monster).also { if (training) it.trainingGoal = -1 })
        return true
    }
}
