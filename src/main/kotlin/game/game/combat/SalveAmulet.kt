package game.combat

import game.combat.spells.CrumbleUndead
import io.luna.game.model.item.Equipment
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.combat.damage.CombatDamageType

/**
 * The salve amulet, which makes melee attacks on the undead a sixth more accurate and stronger.
 *
 * @author cbartram
 */
object SalveAmulet {

    const val ID = 4081

    /**
     * Returns [value], an attack roll or a highest hit of [attacker] against [victim], with what the amulet adds to it.
     */
    @JvmStatic
    fun boost(value: Int, attacker: Mob, victim: Mob, type: CombatDamageType): Int =
        if (applies(attacker, victim, type)) (value * 7L / 6).toInt() else value

    private fun applies(attacker: Mob, victim: Mob, type: CombatDamageType): Boolean =
        type == CombatDamageType.MELEE && attacker is Player && victim is Npc &&
            attacker.equipment?.get(Equipment.AMULET)?.id == ID && CrumbleUndead.isUndead(victim)
}
