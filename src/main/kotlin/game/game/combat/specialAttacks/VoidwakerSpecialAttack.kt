package game.combat.specialAttacks

import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.block.Graphic
import io.luna.game.model.mob.combat.CombatFormula
import io.luna.game.model.mob.combat.attack.PlayerMeleeCombatAttack
import io.luna.game.model.mob.combat.damage.CombatDamage
import io.luna.game.model.mob.combat.damage.CombatDamageRequest
import io.luna.game.model.mob.combat.damage.CombatDamageType
import io.luna.util.parser.impl.ImportedNpcs

/**
 * Disrupt, the special attack of the Voidwaker. It is swung in melee and always hits, with magic damage between half
 * and one and a half times the wielder's maximum melee hit. Protect from Magic lowers it against players, and it gives
 * Magic experience in place of melee experience.
 *
 * @author cbartram
 */
class VoidwakerSpecialAttack(attacker: Player, victim: Mob) :
    PlayerMeleeCombatAttack(attacker, victim, ImportedNpcs.animation(ANIMATION), attacker.combat.weapon.range,
                            attacker.combat.weapon.speed) {

    companion object {

        /**
         * Percentage of a full special bar that the attack takes.
         */
        const val ENERGY_COST = 50

        /**
         * The Old School number of the wielder's animation.
         */
        const val ANIMATION = 11275

        /**
         * The Old School number of the graphic on the wielder.
         */
        const val CAST_GRAPHIC = 2834

        /**
         * The Old School number of the graphic on the target.
         */
        const val IMPACT_GRAPHIC = 2363
    }

    override fun calculateDamage(other: Mob): CombatDamage {
        val maxHit = CombatFormula.calculatePhysicalMaxHit(attacker, CombatFormula.PhysicalType.MELEE)
        val least = maxHit / 2
        val most = maxHit + maxHit / 2
        return CombatDamageRequest.builder(attacker, other, CombatDamageType.MAGIC)
            .setBaseAccuracy(1.0)
            .setBaseMaxHit(most - least)
            .setFlatBonusDamage(least)
            .build().resolve()
    }

    override fun onAttack(damage: CombatDamage?): CombatDamage? {
        if (!attacker.combat.specialBar.checkEnergy(ENERGY_COST)) {
            return null
        }
        val hit = super.onAttack(damage) ?: return null
        attacker.combat.specialBar.drain(ENERGY_COST, true)
        attacker.graphic(Graphic(ImportedNpcs.graphic(CAST_GRAPHIC)))
        victim.graphic(Graphic(ImportedNpcs.graphic(IMPACT_GRAPHIC)))
        return hit
    }

    override fun awardDamageExperience(damage: CombatDamage) {
        val amount = experienceDamage(damage)
        attacker.skill(Skill.MAGIC).addExperience(amount * 2)
        attacker.skill(Skill.HITPOINTS).addExperience(amount * 1.33)
    }
}
