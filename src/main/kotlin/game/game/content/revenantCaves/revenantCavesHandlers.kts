package game.content.revenantCaves

import api.predef.*
import io.luna.util.parser.impl.ImportedNpcs

RevenantCaves.register()

val trader = ImportedNpcs.npc(AncientArtefacts.TRADER)
npc1(trader) { AncientArtefacts.talk(plr) }
for (id in AncientArtefact.IDS) {
    useItem(id).onNpc(trader) { AncientArtefacts.offer(plr, usedItemIndex) }
}
