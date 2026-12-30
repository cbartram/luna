package game.skill.fletching.cutLog

import api.predef.*
import game.skill.fletching.crossbow.Crossbow
import game.skill.fletching.crossbow.CutStockAction
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.dialogue.MakeItemDialogue

/**
 * Opens a [MakeItemDialogueInterface] for cutting logs.
 */
fun openInterface(plr: Player, log: Log) {
    val crossbow = Crossbow.BY_LOG[log.id]
    val items = if (crossbow == null) log.unstrungIds else log.unstrungIds + crossbow.stock
    val labels = if (crossbow == null) log.labels else log.labels + "Crossbow Stock"
    plr.overlays.open(object : MakeItemDialogue(items, labels) {
        override fun make(plr: Player, id: Int, index: Int, forAmount: Int) {
            if (crossbow != null && id == crossbow.stock) {
                CutStockAction.start(plr, crossbow, forAmount)
                return
            }
            val bow = log.menu[index]
            if (plr.fletching.level < log.level(bow)) {
                plr.newDialogue().text(CutLogActionItem.levelMessage(log, bow)).open()
            } else {
                plr.submitAction(CutLogActionItem(plr, log, bow, forAmount))
            }
        }
    })
}

// Intercept item on item event to open interface.
for (log in Log.VALUES) {
    useItem(Log.KNIFE).onItem(log.id) { openInterface(plr, log) }
}