package game.combat.specialAttacks

import game.player.Sound
import io.luna.game.model.LocalProjectile
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.block.Graphic
import io.luna.game.model.mob.combat.AmmoType
import io.luna.game.model.mob.combat.attack.DarkBowCombatAttack
import io.luna.game.model.mob.combat.damage.CombatDamage
import io.luna.game.model.mob.combat.damage.CombatDamageRequest
import io.luna.game.model.mob.combat.damage.CombatDamageType
import io.luna.util.parser.impl.ImportedNpcs

/**
 * The special attack of the dark bow. It needs two arrows, and each of them rolls its own accuracy and damage. An arrow
 * that misses still deals the least damage of the attack, which protection prayers lower like any other hit.
 *
 * @author cbartram
 */
class DarkBowSpecialAttack(attacker: Player, victim: Mob) : DarkBowCombatAttack(attacker, victim) {

    /**
     * The two forms of the special attack.
     *
     * @property strength How much more the maximum hit is.
     * @property least The least damage of an arrow.
     * @property most The most damage of an arrow.
     * @property flight The Old School number of the graphic in flight.
     * @property impact The Old School number of the graphic of a hit.
     * @property sound The sound as the arrows leave the bow.
     */
    enum class Descent(val strength: Double, val least: Int, val most: Int, val flight: Int, val impact: Int,
                       val sound: Sound) {
        DARKNESS(0.3, 5, Int.MAX_VALUE, 1101, 1103, Sound.DESCENT_OF_DARKNESS),
        DRAGONS(0.5, 8, 48, 1099, 1100, Sound.DESCENT_OF_DRAGONS)
    }

    companion object {

        /**
         * Percentage of a full special bar that the attack takes.
         */
        const val ENERGY_COST = 55
    }

    /**
     * The form that the arrows give the attack. Once they are fired, the fired ones decide.
     */
    private val descent: Descent
        get() = if ((launchedAmmo ?: attacker.combat.ammoDef).type == AmmoType.DRAGON_ARROW) Descent.DRAGONS
        else Descent.DARKNESS

    override fun getAttackSound(): Sound = descent.sound

    override fun calculateDamage(other: Mob): CombatDamage =
        CombatDamageRequest.builder(attacker, other, CombatDamageType.RANGED)
            .setPercentBonusStrength(descent.strength)
            .setDamageLimits(descent.least, descent.most)
            .build().resolve()

    override fun onAttack(damage: CombatDamage?): CombatDamage? {
        if (!hasTwoArrows()) {
            attacker.sendMessage("There isn't enough ammo left in your quiver.")
            return null
        }
        if (!attacker.combat.specialBar.checkEnergy(ENERGY_COST)) {
            return null
        }
        val first = super.onAttack(damage) ?: return null
        attacker.combat.specialBar.drain(ENERGY_COST, true)
        setEffects(launchedAmmo.doubleGraphic, { _, _ -> flight(false) }, Graphic(ImportedNpcs.graphic(descent.impact), 96, 0))
        return first
    }

    override fun displaySecondArrow(): LocalProjectile = flight(true).also { it.display() }

    /**
     * Builds the flight of a dragon's head, or of the smoke around an arrow, whose arrow is shown right away.
     */
    private fun flight(second: Boolean): LocalProjectile {
        if (descent == Descent.DARKNESS) {
            flight(attacker, victim, launchedAmmo.projectileId, second).display()
        }
        return flight(attacker, victim, ImportedNpcs.graphic(descent.flight), second)
    }

    override fun onDamageApplied(damage: CombatDamage) {
        super.onDamageApplied(damage)
        attacker.playSound(Sound.DARK_BOW_SPECIAL_HIT)
        (damage.victim as? Player)?.playSound(Sound.DARK_BOW_SPECIAL_HIT)
    }
}
