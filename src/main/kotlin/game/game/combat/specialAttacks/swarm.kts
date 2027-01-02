package game.combat.specialAttacks

import api.combat.specialAttack.SpecialAttackHandler.attack
import game.combat.npcHooks.revenants.WebweaverBow
import io.luna.game.model.mob.combat.SpecialAttackType.WEBWEAVER_BOW
import io.luna.game.model.mob.combat.damage.CombatDamageType.RANGED

/**
 * Swarm, the special attack of the webweaver bow.
 *
 * @author cbartram
 */
attack(type = WEBWEAVER_BOW, drain = WebweaverBow.ENERGY_COST, damageType = RANGED) {
    attack { WebweaverBow.swarm(attacker, victim) }
}
