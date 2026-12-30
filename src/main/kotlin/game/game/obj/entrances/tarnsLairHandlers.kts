package game.obj.entrances

import api.predef.*
import game.content.bankPin.BankPin
import game.obj.crossings.ImportedObjects
import game.skill.agility.shortcut.ShortcutMoves
import io.luna.game.model.item.Item
import io.luna.util.parser.impl.ImportedNpcs

for (id in TarnsLair.JUMPS.map { it.id }.distinct()) {
    object5(ImportedObjects.number(id), { _, _ -> TarnsLair.POLICY }) {
        if (ShortcutMoves.ready(plr)) TarnsLair.jump(plr, gameObject)
    }
}

// The same number also stands where nobody gets to.
object1(ImportedObjects.number(TarnsLair.TARN_DOOR)) {
    plr.sendMessage("The way to Tarn's room is not open yet.")
}

npc1(ImportedNpcs.npc(TarnsLair.BANKER)) {
    plr.newDialogue()
        .npc(ImportedNpcs.npc(TarnsLair.BANKER), "I can open your bank down here,",
             "for a fee of ${TarnsLair.FEE} coins each time.")
        .open()
}

npc3(ImportedNpcs.npc(TarnsLair.BANKER)) {
    // A PIN is asked for before the coins are taken.
    if (!BankPin.mayOpenBank(plr)) return@npc3
    if (plr.inventory.computeAmountForId(995) >= TarnsLair.FEE && plr.inventory.remove(Item(995, TarnsLair.FEE))) {
        plr.bank.open()
    } else {
        plr.sendMessage("Odovacar wants ${TarnsLair.FEE} coins to open your bank.")
    }
}
