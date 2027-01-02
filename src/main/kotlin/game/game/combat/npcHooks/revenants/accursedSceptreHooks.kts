package game.combat.npcHooks.revenants

import api.predef.*
import io.luna.util.parser.impl.ImportedNpcs

if (RevenantWeapons.inCache()) {

    useItem(AccursedSceptre.SKULL).onItem(AccursedSceptre.THAMMARONS_SCEPTRE) { AccursedSceptre.combine(plr) }

    for (part in listOf(AccursedSceptre.SKULL, AccursedSceptre.THAMMARONS_SCEPTRE)) {
        useItem(part).onNpc(ImportedNpcs.npc(AccursedSceptre.PHABELLE_BILE)) {
            AccursedSceptre.askPhabelle(plr, targetNpc.id)
        }
    }

    item3(AccursedSceptre.UNCHARGED) { AccursedSceptre.dismantle(plr, index) }
}
