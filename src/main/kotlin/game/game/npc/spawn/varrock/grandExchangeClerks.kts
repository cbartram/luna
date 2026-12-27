package game.npc.spawn.varrock

import api.predef.*
import engine.bank.Banking
import engine.exchange.ExchangeDesk
import game.obj.crossings.ImportedObjects
import io.luna.game.model.mob.Player
import io.luna.util.parser.impl.ImportedNpcs

fun talk(plr: Player, clerk: Int) {
    if (!ExchangeDesk.isAvailable(plr)) {
        plr.newDialogue().npc(clerk, listOf(
            "Welcome to the Grand Exchange! We are not open for trading yet, but the bankers beside me are.",
            "The exchange is still being set up. Until then, you will find plenty of traders at the west bank.")
            .random()).open()
        return
    }
    val greeting = if (plr.world.exchange?.isEnabled == false) {
        "We take no new offers at the moment, but you can still abort yours and collect what is yours."
    } else {
        "Welcome to the Grand Exchange. Would you like to set up an offer?"
    }
    plr.newDialogue()
        .npc(clerk, greeting)
        .options("How does the Grand Exchange work?", { explain(it, clerk) },
                 "I'd like to set up trade offers please.", {
                     it.overlays.closeWindows()
                     ExchangeDesk.exchange(it, clerk)
                 },
                 "I'm fine, thanks.", { it.overlays.closeWindows() })
        .open()
}

fun explain(plr: Player, clerk: Int) {
    plr.newDialogue()
        .npc(clerk, "You make an offer to buy or to sell an item, for the price that you choose. When somebody else's " +
                "offer meets yours, the trade happens by itself.")
        .npc(clerk, "You don't have to wait here for it. Come back to me whenever you like and collect what you have " +
                "traded.")
        .open()
}

// The clerks at the desks of the Grand Exchange and the booths in front of them. The clerks serve customers over their
// desks, so they have the reach of a banker.
// TODO The "Sets" option of the clerks, which the map importer leaves out until item sets exist.
for (npc in 2148..2151) {
    val clerk = ImportedNpcs.npc(npc)
    npc1(clerk, { _, _ -> Banking.BANKER_POLICY }) { talk(plr, clerk) }
    npc2(clerk, { _, _ -> Banking.BANKER_POLICY }) { ExchangeDesk.exchange(plr, clerk) }
    npc3(clerk, { _, _ -> Banking.BANKER_POLICY }) { ExchangeDesk.history(plr, clerk) }
}

// The booth with a banker behind it is a bank, so openBank.kts gives it its clicks. This one has a clerk behind it.
ImportedObjects.all[10061]?.let { booth ->
    object1(booth) { ExchangeDesk.exchange(plr) }
    object3(booth) { ExchangeDesk.collect(plr) }
}
