package game.combat.specialAttacks

import api.combat.magic.CombatSpellHandler
import api.combat.specialAttack.SpecialAttackHandler.attack
import api.predef.*
import api.predef.ext.ticks
import engine.combat.status.hooks.PoisonStatusEffect
import game.combat.npcHooks.KrakenWeapons
import game.player.Sound
import io.luna.game.model.mob.block.Graphic
import io.luna.game.model.mob.combat.SpecialAttackType.ABYSSAL_TENTACLE

/**
 * The graphic of the tentacle around its victim.
 */
val BINDING_GRAPHIC = Graphic(341, 100, 0)

/**
 * How long the victim is held, in ticks.
 */
val BINDING_TICKS = 8

/**
 * How often the special attack poisons.
 */
val BINDING_POISON_CHANCE = 0.5

/*
 * Binding Tentacle holds its victim still, and poisons more often than an ordinary attack.
 */
attack(type = ABYSSAL_TENTACLE, drain = 50) {

    launchSound = Sound.ENERGYDRAIN

    launched {
        KrakenWeapons.wear(attacker)
        damage
    }

    arrived {
        victim.graphic(BINDING_GRAPHIC)
        if (damage.isAccurate) {
            CombatSpellHandler.immobilize(attacker, victim, BINDING_TICKS.ticks)
            if (rand(BINDING_POISON_CHANCE)) {
                victim.status.add(PoisonStatusEffect(victim, KrakenWeapons.POISON_SEVERITY), false)
            }
        }
    }
}
