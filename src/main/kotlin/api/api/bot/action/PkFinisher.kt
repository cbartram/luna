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
     * Whether a bot changes to the weapon of [special] only for its special attack, to finish somebody in reach.
     */
    fun isFinisher(special: PkSpecial?): Boolean = special == PkSpecial.DRAGON_DAGGER || special == PkSpecial.GRANITE_MAUL

    fun canSpec(weapon: Int, energy: Int): Boolean =
        weapon != Pickaxe.DRAGON.id && weapon != Axe.DRAGON.id && weapon in SpecialAttackHandler.getAllWeaponIds() && energy >= SpecialAttackHandler.getDrain(weapon)

    /**
     * Returns the weapon to finish an opponent with.
     *
     * @param special The weapon whose special attack is ready, if any.
     */
    fun choose(whipAvailable: Boolean, special: Int?): Int? = special ?: if (whipAvailable) WHIP else null
}
