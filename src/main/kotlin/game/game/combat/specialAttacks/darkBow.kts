package game.combat.specialAttacks

import api.combat.specialAttack.SpecialAttackHandler.attack
import io.luna.game.model.mob.combat.SpecialAttackType.DARK_BOW
import io.luna.game.model.mob.combat.damage.CombatDamageType.RANGED

/**
 * Descent of Darkness, and Descent of Dragons with dragon arrows.
 *
 * @author cbartram
 */
attack(type = DARK_BOW, drain = DarkBowSpecialAttack.ENERGY_COST, damageType = RANGED) {
    attack { DarkBowSpecialAttack(attacker, victim) }
}
