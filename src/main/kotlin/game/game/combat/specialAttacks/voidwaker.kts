package game.combat.specialAttacks

import api.combat.specialAttack.SpecialAttackHandler.attack
import io.luna.game.model.mob.combat.SpecialAttackType.VOIDWAKER
import io.luna.game.model.mob.combat.damage.CombatDamageType.MAGIC

/**
 * Disrupt.
 *
 * @author cbartram
 */
attack(type = VOIDWAKER, drain = VoidwakerSpecialAttack.ENERGY_COST, damageType = MAGIC) {
    attack { VoidwakerSpecialAttack(attacker, victim) }
}
