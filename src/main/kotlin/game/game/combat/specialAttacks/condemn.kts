package game.combat.specialAttacks

import api.combat.specialAttack.SpecialAttackHandler.attack
import game.combat.npcHooks.revenants.AccursedSceptre
import io.luna.game.model.mob.combat.SpecialAttackType.ACCURSED_SCEPTRE
import io.luna.game.model.mob.combat.damage.CombatDamageType.MAGIC

/**
 * Condemn, the special attack of the accursed sceptre.
 *
 * @author cbartram
 */
attack(type = ACCURSED_SCEPTRE, drain = AccursedSceptre.ENERGY_COST, damageType = MAGIC) {
    attack { AccursedSceptre.condemn(attacker, victim) }
}
