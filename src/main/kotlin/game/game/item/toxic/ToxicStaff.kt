package game.item.toxic

import api.item.charge.ChargedWeapons
import api.predef.*
import api.predef.ext.*
import io.luna.game.model.item.Equipment
import io.luna.game.model.mob.Player

/**
 * The toxic staff of the dead. It does all that the staff of the dead does, see
 * [game.combat.specialAttacks.PowerOfDeath]. With scales inside it is more accurate with spells, and puts venom on others.
 *
 * @author cbartram
 */
object ToxicStaff {

    const val UNCHARGED = 8294
    const val CHARGED = 8296

    /**
     * The staff that the fang goes on.
     */
    const val STAFF_OF_THE_DEAD = 8261

    /**
     * How long ten scales last in a fight.
     */
    const val TICKS = 100

    /**
     * Lets the staff of [plr], who is in a fight, take its scales.
     */
    fun wear(plr: Player) {
        if (plr.equipment.weapon?.id != CHARGED) return
        if (ZulrahScales.wear(plr, Equipment.WEAPON, TICKS)) plr.sendMessage("Your toxic staff has run out of scales.")
    }

    /**
     * Whether [plr] wields a staff with scales inside.
     */
    fun isCharged(plr: Player): Boolean =
        plr.equipment.weapon?.id == CHARGED && ChargedWeapons.chargesLeft(plr.equipment.weapon) > 0
}
