package game.item.degradable.jewellery

import api.predef.*
import api.combat.npc.NpcCombatHandler
import engine.bot.economy.BotConsumableDemand
import game.item.degradable.DegradableEquipmentHandler
import game.item.degradable.DegradableEquipmentHandler.ringOfRecoilCharges
import io.luna.game.event.impl.CombatDamageReceivedEvent
import io.luna.game.model.item.Equipment
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.block.Hit.HitType
import io.luna.util.parser.impl.ImportedNpcs
import kotlin.math.floor

/**
 * Monsters that the ring does nothing to: Callisto, Artio, Calvar'ion and his hounds, and Spindel.
 */
val IMMUNE = setOf(6609, 11992, 11993, 11994, 11998, 12107, 12108).map { ImportedNpcs.npc(it) }.toSet()

// Reflect damage whenever the player is wearing the ring and is hit for > 0.
on(CombatDamageReceivedEvent::class) {
    val rawAmount = damage.rawAmount
    if (plr.equipment.ring?.id == 2550 && damage.attacker.isAlive && rawAmount > 0 &&
            (damage.attacker as? Npc)?.id !in IMMUNE) {
        var reflected = (floor(rawAmount * 0.10) + 1).toInt()
        val charges = plr.ringOfRecoilCharges
        if (reflected > charges) {
            reflected = charges
        }
        reflected = reflected.coerceAtLeast(0)
        val npc = damage.attacker as? Npc
        if (npc != null) reflected = reflected.coerceAtMost(npc.health.coerceAtLeast(0))
        plr.ringOfRecoilCharges -= reflected
        // Native finishing protection preserves one hitpoint without refunding the reflected hit's charge cost.
        val applied = if (npc != null) NpcCombatHandler.capIndirectDamage(npc, reflected) else reflected
        damage.attacker.damage(applied, HitType.NORMAL, plr)
        if (plr.ringOfRecoilCharges <= 0) {
            plr.equipment[Equipment.RING] = null
            plr.sendMessage("Your Ring of Recoil shatters.")
            plr.ringOfRecoilCharges = DegradableEquipmentHandler.RING_OF_RECOIL_CHARGES
            BotConsumableDemand.depleted(plr, 2550)
        }
    }
}
