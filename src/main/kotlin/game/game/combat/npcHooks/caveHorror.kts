package game.combat.npcHooks

import api.combat.npc.NpcCombatHandler.combat
import api.predef.*
import api.predef.ext.*
import game.content.mosLeHarmless.MosLeHarmlessCave
import io.luna.Luna
import io.luna.game.model.item.Equipment
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.combat.damage.CombatDamageRequest
import io.luna.game.model.mob.combat.damage.CombatDamageType
import io.luna.util.parser.impl.ImportedNpcs

/**
 * Cave horrors kick and scream, both of them melee attacks against magic defence. Against a player without a witchwood
 * icon every attack is a scream that always takes a tenth of their base Hitpoints, which Protect from Melee stops.
 * With the icon the scream rolls like the kick. The icon is checked when the attack is launched.
 */
val kick = ImportedNpcs.animation(4234)
val scream = ImportedNpcs.animation(4237)

fun unguarded(victim: Any) = victim is Player && victim.equipment[Equipment.AMULET]?.id != MosLeHarmlessCave.WITCHWOOD_ICON &&
        Luna.settings().skills().slayerEquipmentNeeded()

combat(*(1047..1051).map { ImportedNpcs.npc(it) }.toIntArray()) {
    attack {
        if (unguarded(other) || randBoolean()) {
            melee(animationId = scream, speed = 5, magicDefence = true) {
                val victim = other
                if (victim is Player && unguarded(victim)) {
                    CombatDamageRequest.builder(npc, victim, CombatDamageType.MELEE)
                        .setBaseAccuracy(1.0)
                        .setFlatBonusAccuracy(1.0)
                        .setBaseMaxHit(0)
                        .setFlatBonusDamage(victim.hitpoints.staticLevel / 10)
                        .build().resolve()
                } else {
                    it
                }
            }
        } else {
            melee(animationId = kick, magicDefence = true)
        }
    }
}
