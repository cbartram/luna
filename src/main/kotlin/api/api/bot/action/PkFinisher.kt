package api.bot.action

import api.combat.specialAttack.SpecialAttackHandler
import game.skill.mining.Pickaxe
import game.skill.woodcutting.cutTree.Axe

/**
 * Chooses a carried melee finisher using the native dagger's energy cost. The whip needs no energy.
 *
 * @author lare96
 */
internal object PkFinisher {
    const val WHIP = 4151

    /**
     * All versions of the dragon dagger, the poisoned ones first.
     */
    val DRAGON_DAGGERS = listOf(5698, 5680, 1231, 1215)

    fun canSpec(weapon: Int, energy: Int): Boolean =
        weapon != Pickaxe.DRAGON.id && weapon != Axe.DRAGON.id && weapon in SpecialAttackHandler.getAllWeaponIds() && energy >= SpecialAttackHandler.getDrain(weapon)

    /**
     * Returns the weapon to finish an opponent with.
     *
     * @param dagger The dragon dagger that is ready, if any.
     */
    fun choose(whipAvailable: Boolean, dagger: Int?): Int? = dagger ?: if (whipAvailable) WHIP else null
}
