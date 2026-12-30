package game.content.morUlRek

import api.attr.Attr
import api.attr.getValue
import api.attr.setValue
import game.content.fightCave.FightCave
import io.luna.game.model.mob.Player

/**
 * Mor Ul Rek, the city of the TzHaar. Its inner city is only open to those who have shown the TzHaar a fire cape, which
 * they need to do once. Anybody who is inside may leave.
 */
object MorUlRek {

    /**
     * Whether the player has passed into the inner city before. Saved with the player.
     */
    var Player.morUlRekShown by Attr.boolean().persist("mor_ul_rek_shown")

    /**
     * Whether [plr] may pass a hot vent door into the inner city.
     */
    fun mayEnter(plr: Player) = plr.morUlRekShown || FightCave.hasFireCape(plr)
}
