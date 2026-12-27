package game.combat.specialAttacks

import api.combat.specialAttack.SpecialAttackHandler.activation
import api.predef.*
import io.luna.game.model.mob.block.Animation
import io.luna.game.model.mob.block.Animation.AnimationPriority
import io.luna.game.model.mob.combat.SpecialAttackType.DRAGON_PICKAXE
import io.luna.util.parser.impl.ImportedNpcs

/**
 * The animation played during the special attack.
 */
val ANIMATION = Animation(ImportedNpcs.animation(7138), AnimationPriority.HIGH)

/*
 * Rock Knocker: uses all special energy and raises Mining by 3.
 */
activation(type = DRAGON_PICKAXE, drain = 100) {
    animation(ANIMATION)
    speak("Smashing!")
    mining.boost(3)
}
