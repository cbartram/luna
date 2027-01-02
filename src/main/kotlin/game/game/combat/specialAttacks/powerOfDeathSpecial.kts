package game.combat.specialAttacks

import api.combat.player.PlayerCombatHandler
import api.combat.specialAttack.SpecialAttackHandler.activation
import io.luna.game.model.mob.combat.SpecialAttackType.POWER_OF_DEATH

/**
 * Power of Death, the special attack of the staff of the dead and the staff of light.
 *
 * @author cbartram
 */
activation(type = POWER_OF_DEATH, drain = 100) {
    PowerOfDeath.activate(this)
}

PlayerCombatHandler.damageReduction(PowerOfDeath::applies, PowerOfDeath::reduce)
