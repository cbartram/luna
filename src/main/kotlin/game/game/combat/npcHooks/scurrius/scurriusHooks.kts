package game.combat.npcHooks.scurrius

import api.bot.action.prayer.MonsterStyles
import api.combat.npc.NpcCombatHandler.combat
import engine.combat.prayer.CombatPrayer
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.combat.damage.CombatDamageRequest
import io.luna.game.model.mob.combat.damage.CombatDamageType

MonsterStyles.watch(Scurrius.ID) { Scurrius.style(it) }

combat(Scurrius.ID) {
    damageExperienceMultiplier = Scurrius.EXPERIENCE
    attack { Scurrius.fight(npc).attack(other) }
    // He has no animation to block with, and one would cut his attacks short.
    defend { animationId = null }
}

combat(Scurrius.RAT) {
    attack {
        melee(launch = {
            val player = victim as? Player
            val prays = player != null && player.combat.prayers.isActive(CombatPrayer.PROTECT_FROM_MELEE)
            CombatDamageRequest.builder(attacker, victim, CombatDamageType.MELEE)
                .setBaseMaxHit(if (prays) Scurrius.RAT_MAX_HIT_PRAYER else Scurrius.RAT_MAX_HIT)
                .ignoreProtectionPrayers()
                .build().resolve()
        })
    }
    defend {
        // Any attack of a player kills them.
        val type = damage?.type
        if (other is Player && type != null) {
            damage = CombatDamageRequest.builder(other, npc, type)
                .setBaseAccuracy(1.0)
                .setBaseMaxHit(0)
                .setFlatBonusDamage(npc.health)
                .build().resolve()
        }
    }
}
