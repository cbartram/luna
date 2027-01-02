package engine.combat.death

import api.bot.isRealBot
import api.bot.script.BotAim

import api.combat.death.DeathHookHandler
import api.combat.death.DeathHookHandler.deathItems
import api.combat.death.PlayerDeathItems
import api.combat.death.PlayerGraves
import api.bot.social.BotWildernessLures
import api.predef.*
import api.predef.ext.*
import engine.bot.speech.BotPkDeathMessages
import engine.bot.speech.BotReactions
import engine.bot.speech.BotPkingSpeechPool
import engine.controllers.Controllers.inWilderness
import engine.item.developerItem.DeveloperItemHandler
import game.bot.scripts.DeathReflexScript.Companion.lastKiller
import game.content.respawn.RespawnPoint
import game.content.revenantCaves.RevenantCaves
import game.content.wildernessLairs.WildernessLairs
import game.player.Animations
import game.player.Jingles
import game.skill.runecrafting.essencePouch.EssencePouch
import io.luna.Luna
import io.luna.game.model.chunk.ChunkUpdatableView
import io.luna.game.model.item.DeathGroundItem
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.block.Animation.AnimationPriority
import game.bot.scripts.combat.LairRaids
import game.content.zulrah.ZulrahRetrieval
import io.luna.game.model.mob.bot.Bot

/**
 * Builds and registers the default death hook for all players. A death that [PlayerGraves.appliesTo] puts the lost
 * items into a grave, and every other death drops them.
 */
DeathHookHandler.setDefaultHook(Player::class) {
    preDeath {
        victim.sendMessage("Oh dear, you have died!")
        victim.animation(Animations.DEATH, AnimationPriority.IMMUTABLE)
        victim.playJingle(Jingles.DEATH_2)
        BotReactions.reactToOtherDied(source, victim)
        if (victim.isRealBot()) {
            (victim as? Bot)?.let {
                engine.bot.coordinator.EquipmentDropJobs.death(it)
                it.memory.diary.died()
            }
            // The damage stack only counts players, so an NPC killer is the attacker of the last hit.
            val killer = source ?: victim.combat.lastDamageReceived?.attacker?.takeIf { it != victim }
            victim.lastKiller = killer
            if (killer != null) BotReactions.reactToDied(victim, killer)
            BotAim.died(victim)
        }
        if (source.isRealBot()) BotReactions.reactToKill(source, victim)
    }

    death {
        RevenantCaves.died(victim, source)
        WildernessLairs.died(victim, source)
        LairRaids.live.died(victim, source)

        // Admin+ don't lose any items in production mode.
        if (!PlayerDeathItems.losesItems(victim, Luna.settings().game().betaMode())) {
            BotWildernessLures.onDeath(victim, source, false)
            return@death
        }

        ZulrahRetrieval.died(victim)
        DeveloperItemHandler.destroy(victim)
        EssencePouch.loseOnDeath(victim)
        val removedItems = removeAll(sort = false)
        if (removedItems.isNotEmpty()) {
            val selection = PlayerDeathItems.select(removedItems, PlayerDeathItems.keepCount(victim))
            BotWildernessLures.onDeath(victim, source, selection.lost.isNotEmpty())
            val unplaced = PlayerDeathItems.returnKept(victim, selection.kept)
            if (victim.isEventBot) return@death

            if (unplaced.isNotEmpty()) {
                // The player respawns there in a moment, and only they can see the items at first.
                val respawn = RespawnPoint.position(victim)
                unplaced.forEach { world.addItem(it, respawn, victim) }
                victim.sendMessage("Your bank is full too, so pick up your kept items where you respawn.")
            }

            val view =
                if (source is Player) ChunkUpdatableView.localView(source) else ChunkUpdatableView.localView(victim)
            // Everybody can take what a revenant made somebody lose, except for what nobody else may own.
            val open = RevenantCaves.losesToAll(victim, source)
            world.addItem(DeathGroundItem(ctx, 526, 1, victim.position, view, victim))
            val lost = selection.lost.flatMap { PlayerDeathItems.fallApart(it) }.filter { it.amount > 0 }
            if (ZulrahRetrieval.appliesTo(victim)) {
                ZulrahRetrieval.take(victim, lost)
                return@death
            }
            if (PlayerGraves.appliesTo(victim, source)) {
                PlayerGraves.bury(victim, lost)
                return@death
            }
            lost.forEach {
                // Only a stackable item lies on the ground as one pile.
                val piles = if (it.itemDef.isStackable) listOf(it.amount) else List(it.amount) { 1 }
                val itemView = if (open && it.itemDef.isTradeable) ChunkUpdatableView.globalView() else view
                for (amount in piles) {
                    val groundItem = DeathGroundItem(ctx, it.id, amount, victim.position, itemView, victim)
                    world.addItem(groundItem)
                    // Retain every generated drop in the recovery collection, including earlier unrecovered drops.
                    victim.deathItems += groundItem
                }
            }
        } else BotWildernessLures.onDeath(victim, source, false)
    }

    postDeath {
        if (source.isRealBot() && victim.inWilderness()) BotPkingSpeechPool.knockout(source, victim)
        BotPkDeathMessages.live.onDeath(victim, source)
        victim.move(RespawnPoint.position(victim))
        PlayerGraves.respawned(victim)
    }
}
