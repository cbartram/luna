package game.skill.magic

import api.item.charge.ChargedWeapons
import api.predef.weapon
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import java.util.concurrent.ThreadLocalRandom

/**
 * Bryophyta's staff, which holds nature runes. They pay for spells as if they were in the inventory, and now and then
 * a spell takes one rune less.
 *
 * @author cbartram
 */
object BryophytasStaff {

    /**
     * The essence that turns a battlestaff into the staff.
     */
    const val ESSENCE = 8214

    /**
     * The staff without runes.
     */
    const val EMPTY = 8216

    /**
     * The staff with runes inside.
     */
    const val CHARGED = 8218

    /**
     * One spell in this many leaves a nature rune in the staff.
     */
    const val SAVE_CHANCE = 15

    /**
     * How many nature runes are inside [weapon], or 0 for any other weapon.
     */
    fun runes(weapon: Item?): Int =
        if (weapon?.id == CHARGED) ChargedWeapons.contents(weapon).sumOf { it.amount } else 0

    /**
     * Takes the [amount] of nature runes that a spell needs out of the staff that [plr] wields. The chance to save a
     * rune is one for each spell, whatever it costs, and saves a single rune.
     *
     * @param roll Returns a number from 0 to [SAVE_CHANCE] (exclusive). A 0 saves the rune.
     */
    fun use(plr: Player, amount: Int, roll: () -> Int = { ThreadLocalRandom.current().nextInt(SAVE_CHANCE) }) {
        if (runes(plr.equipment.weapon) == 0) return
        val used = if (roll() == 0) amount - 1 else amount
        ChargedWeapons.take(plr, Rune.NATURE.id, used)
    }
}
