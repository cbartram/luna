package game.item.toxic

import api.attr.Attr
import api.attr.getValue
import api.attr.setValue
import api.item.charge.ChargedWeapons
import api.predef.*
import api.predef.ext.*
import io.luna.game.model.mob.Player

/**
 * Zulrah's scales, which charge all of her items.
 *
 * @author cbartram
 */
object ZulrahScales {

    const val SCALES = 8282

    /**
     * What somebody gets for a fang, the visage, or an empty blowpipe or helm that they take apart.
     */
    const val DISMANTLED = 20_000

    /**
     * How many scales a worn item takes at the start of a fight, and again each time after as many ticks as it lasts.
     */
    const val WORN_COST = 10

    /**
     * The tick from which on the helm and the staff take scales again, by the slot they are worn in.
     */
    private var Player.nextScales by Attr.map<Int, Long>()

    /**
     * Lets what [player], who is fighting, wears in [slot] take its scales if [ticks] have passed since the last time.
     *
     * @return `true` if that used up the last of them.
     */
    fun wear(player: Player, slot: Int, ticks: Int): Boolean {
        val now = player.world.currentTick
        if (now < (player.nextScales[slot] ?: 0L)) return false
        player.nextScales[slot] = now + ticks
        repeat(WORN_COST) {
            if (ChargedWeapons.use(player, slot) == null) return false
            if (ChargedWeapons.chargesLeft(player.equipment[slot]) == 0) return true
        }
        return false
    }
}
