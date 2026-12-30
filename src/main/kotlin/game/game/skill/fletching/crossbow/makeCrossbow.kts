package game.skill.fletching.crossbow

import api.predef.*
import game.skill.fletching.cutLog.Log
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.dialogue.MakeItemDialogue

/**
 * Asks how many of [item] to make, and hands the amount to [action].
 */
fun ask(plr: Player, item: Int, action: (Player, Int) -> Unit) {
    plr.overlays.open(object : MakeItemDialogue(item) {
        override fun make(plr: Player, id: Int, index: Int, forAmount: Int) = action(plr, forAmount)
    })
}

for (crossbow in Crossbow.entries) {
    // The menu of the logs that bows are made of has the stock too. Teak and mahogany only give stocks.
    if (Log.VALUES.none { it.id == crossbow.log }) {
        useItem(Log.KNIFE).onItem(crossbow.log) {
            ask(plr, crossbow.stock) { plr, times -> CutStockAction.start(plr, crossbow, times) }
        }
    }
    useItem(crossbow.stock).onItem(crossbow.limbs.id) {
        ask(plr, crossbow.unstrung) { plr, times -> plr.submitAction(JoinCrossbowAction(plr, crossbow, times)) }
    }
    useItem(Crossbow.STRING).onItem(crossbow.unstrung) {
        ask(plr, crossbow.strung) { plr, times -> plr.submitAction(StringCrossbowAction(plr, crossbow, times)) }
    }
}
