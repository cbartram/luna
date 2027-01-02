package game.combat.npcHooks.bryophyta

import api.bot.action.prayer.MonsterStyles
import api.combat.death.DeathHookHandler
import api.combat.npc.NpcCombatHandler.combat
import api.predef.*
import game.combat.npcHooks.bryophyta.BryophytaFight.Companion.BRYOPHYTA
import game.combat.npcHooks.bryophyta.BryophytaFight.Companion.GROWTHLING
import io.luna.game.model.item.Equipment.EquipmentBonus
import io.luna.game.model.mob.combat.CombatSpell
import io.luna.game.model.mob.combat.damage.CombatDamageRequest
import io.luna.game.model.mob.combat.damage.CombatDamageType

// Next to her both attacks are as likely, and the blow is the stronger one.
MonsterStyles.watch(BRYOPHYTA) { boss ->
    val near = boss.combat.target?.let { BryophytaAttack.isInReach(boss, it) } == true
    if (near) CombatDamageType.MELEE else CombatDamageType.MAGIC
}

combat(BRYOPHYTA) {
    damageExperienceMultiplier = 1.025
    spellWeakness = listOf(CombatSpell.FIRE_STRIKE, CombatSpell.FIRE_BOLT, CombatSpell.FIRE_BLAST, CombatSpell.FIRE_WAVE)
        .associateWith { 0.5 }
    // Only poison and venom get past the growthlings, not recoil.
    softensPoison = false
    softenIndirectDamage = { npc, amount -> if (BryophytaFight.of(npc).isProtected) 0 else amount }

    attack {
        combat.setAttackBonusType(EquipmentBonus.CRUSH_ATTACK)
        BryophytaAttack.next(npc, other)
    }
    defend {
        if (BryophytaFight.of(npc).isProtected) {
            damage = damage?.let { CombatDamageRequest.zero(it.attacker, it.victim, it.type).resolve() }
        }
    }
    // After the hit and not before, so that growthlings void the other hits of the same attack.
    afterDamage { BryophytaFight.of(this).countAttack(it.attacker) }
}

combat(GROWTHLING) {
    poisonCanKill = false
    defend { damage = GrowthlingCut.hit(other, npc, damage) }
}

for (tool in GrowthlingCut.TOOLS) {
    useItem(tool).onNpc(GROWTHLING) { GrowthlingCut.cut(plr, targetNpc, usedItemId) }
}

DeathHookHandler.addNpcHook(BRYOPHYTA) {
    preDeath(reset = false) { BryophytaFight.of(victim).end() }
    DeathHookHandler.defaultNpcHook?.invoke(this)
}
