package game.npc.spawn.varrock

import api.predef.*
import engine.bank.Banking
import engine.exchange.ExchangeDesk
import game.obj.crossings.ImportedObjects
import io.luna.util.parser.impl.ImportedNpcs

// The clerks at the desks of the Grand Exchange and the booths in front of them. The clerks serve customers over their
// desks, so they have the reach of a banker.
// TODO The "Sets" option of the clerks, which the map importer leaves out until item sets exist.
for (npc in 2148..2151) {
    val clerk = ImportedNpcs.npc(npc)
    npc1(clerk, { _, _ -> Banking.BANKER_POLICY }) {
        plr.newDialogue().npc(clerk, listOf(
            "Welcome to the Grand Exchange! We are not open for trading yet, but the bankers beside me are.",
            "The exchange is still being set up. Until then, you will find plenty of traders at the west bank.")
            .random()).open()
    }
    npc2(clerk, { _, _ -> Banking.BANKER_POLICY }) { ExchangeDesk.exchange(plr, clerk) }
    npc3(clerk, { _, _ -> Banking.BANKER_POLICY }) { ExchangeDesk.history(plr, clerk) }
}

// The booth with a banker behind it is a bank, so openBank.kts gives it its clicks. This one has a clerk behind it.
ImportedObjects.all[10061]?.let { booth ->
    object1(booth) { ExchangeDesk.exchange(plr) }
    object3(booth) { ExchangeDesk.collect(plr) }
}
