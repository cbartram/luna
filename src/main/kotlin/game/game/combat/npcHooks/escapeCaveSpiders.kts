package game.combat.npcHooks

import api.combat.npc.NpcCombatHandler.combat
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.combat.AmmoType
import io.luna.game.model.mob.combat.damage.CombatDamageType
import io.luna.game.model.mob.combat.attack.RangedCombatAttack
import io.luna.game.model.mob.combat.damage.CombatDamage
import io.luna.game.model.mob.combat.damage.CombatDamageRequest
import io.luna.util.parser.impl.ImportedNpcs

// The poison spiders of the Escape Caves shoot, and no protection prayer stops it.
combat(ImportedNpcs.npc(11990)) {
    attack {
        object : RangedCombatAttack<Npc>(npc, other, npc.combat.getAttackAnimation(CombatDamageType.RANGED), null,
                                          AmmoType.IRON_DART.def.projectile, null,
                                          npc.combatDef().attackSpeed, 8) {
            override fun calculateDamage(other: Mob): CombatDamage =
                CombatDamageRequest.Builder(attacker, other, CombatDamageType.RANGED)
                    .setBaseMaxHit(npc.combatDef().maximumHit).ignoreProtectionPrayers().build().resolve()
        }
    }
}
