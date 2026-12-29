package game.combat.npcHooks

import api.combat.npc.NpcCombatHandler.combat
import api.predef.*
import io.luna.Luna
import io.luna.game.model.LocalProjectile
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.combat.damage.CombatDamageRequest
import io.luna.game.model.mob.combat.damage.CombatDamageType
import io.luna.util.parser.impl.ImportedNpcs

/**
 * The wearable face mask item id.
 */
val MASK = 4164

/**
 * The Slayer helmet, which has a face mask built in.
 */
val SLAYER_HELMET = 7962

/**
 * The smoke that a smoke devil throws, which looks like that of Smoke Rush.
 */
val SMOKE: (Mob, Mob) -> LocalProjectile = { mob, other ->
    val duration = 32 + mob.position.computeLongestDistance(other.position) * 10
    LocalProjectile.followEntity(mob.context)
        .setSourceEntity(mob)
        .setTargetEntity(other)
        .setId(384)
        .setTiming(32, duration)
        .setStartHeight(31)
        .setEndHeight(31)
        .setInitialSlope(5)
        .build()
}

// Smoke devils attack from a distance. Without a face mask or a Slayer helmet their smoke cannot be blocked: it always
// hurts and drains, as that of a dust devil does.
combat(ImportedNpcs.npc(498)) {
    attack {
        val victim = other
        val chokes = Luna.settings().skills().slayerEquipmentNeeded() && victim is Player &&
                victim.equipment.head?.id != MASK && victim.equipment.head?.id != SLAYER_HELMET
        ranged(start = null, projectile = SMOKE, animationId = ImportedNpcs.animation(3847), range = 7) { damage ->
            if (!chokes || victim !is Player) {
                damage
            } else {
                victim.attack.level = 1
                victim.strength.level = 1
                victim.ranged.level = 1
                victim.magic.level = 1
                victim.prayer.weaken(victim.prayer.level / 2)
                val agility = victim.agility.weaken(victim.agility.level / 2)
                val defence = victim.defence.weaken(victim.defence.level / 2)
                if (agility && defence) {
                    victim.sendMessage("You have been weakened.")
                }
                CombatDamageRequest.builder(npc, victim, CombatDamageType.RANGED)
                    .setBaseAccuracy(1.0)
                    .setFlatBonusAccuracy(1.0)
                    .setBaseMaxHit(0)
                    .setFlatBonusDamage(16)
                    .ignoreProtectionPrayers()
                    .build().resolve()
            }
        }
    }
}
