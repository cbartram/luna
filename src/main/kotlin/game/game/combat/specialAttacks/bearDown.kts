package game.combat.specialAttacks

import api.combat.specialAttack.SpecialAttackHandler.attack
import game.combat.npcHooks.revenants.UrsineChainmace
import io.luna.game.model.mob.combat.SpecialAttackType.URSINE_CHAINMACE
import io.luna.game.model.mob.combat.damage.CombatDamageType.MELEE

/**
 * Bear Down, the special attack of the ursine chainmace.
 *
 * @author cbartram
 */
attack(type = URSINE_CHAINMACE, drain = UrsineChainmace.ENERGY_COST, damageType = MELEE) {
    attack { UrsineChainmace.bearDown(attacker, victim) }
}
