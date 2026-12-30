package game.npc.spawn.tzhaar

import api.predef.*
import engine.bank.Banking
import engine.exchange.ExchangeDesk
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.dialogue.DialogueUtils
import io.luna.util.parser.impl.ImportedNpcs

/**
 * TzHaar-Ket-Yil, who minds the bank of the inner city.
 */
val KET_YIL = ImportedNpcs.npc(7678)

/**
 * The stronger TzHaar-Ket of the inner city.
 */
val INNER_KET = ImportedNpcs.npc(7679)

/**
 * Lets the NPC [id] say [line].
 */
fun says(plr: Player, id: Int, line: String) =
    plr.newDialogue().npc(id, *DialogueUtils.splitChatLines(line)).open()

npc1(KET_YIL, { _, _ -> Banking.BANKER_POLICY }) {
    plr.newDialogue()
        .npc(KET_YIL, *DialogueUtils.splitChatLines("Can I help you ${TzHaarNames.name(plr)}?"))
        .options("I'd like to access my bank account, please.", { it.bank.open() },
                 "No I'm fine thanks.", { it.newDialogue().player("No I'm fine thanks.").open() })
        .open()
}

// His "Bank" and "Collect" are the third and fourth options of his menu.
npc2(KET_YIL, { _, _ -> Banking.BANKER_POLICY }) { plr.bank.open() }
npc3(KET_YIL, { _, _ -> Banking.BANKER_POLICY }) { ExchangeDesk.collect(plr) }

npc1(INNER_KET) { says(plr, INNER_KET, "Watch your step in the inner city, ${TzHaarNames.title(plr)}.") }

// TzHaar-Mej-Dir and TzHaar-Mej-Bal keep the resting chambers.
for ((id, line) in listOf(
    ImportedNpcs.npc(7680) to "Hush JalYt. The TzHaar in this chamber rest, so that they may live longer.",
    ImportedNpcs.npc(7681) to "Do not disturb the resting ones, JalYt.")) {
    npc1(id) { says(plr, id, line) }
}

// The Inferno and its boss are not part of the game yet.
val KET_KEH = ImportedNpcs.npc(7690)
npc1(KET_KEH) { says(plr, KET_KEH, "The Inferno is not open to JalYt yet.") }
