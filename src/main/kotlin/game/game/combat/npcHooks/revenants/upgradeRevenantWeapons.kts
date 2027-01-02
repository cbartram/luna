package game.combat.npcHooks.revenants

import api.predef.*
import io.luna.util.parser.impl.ImportedNpcs

if (RevenantWeapons.inCache()) {

    for (upgrade in listOf(AccursedSceptre.UPGRADE, UrsineChainmace.UPGRADE, WebweaverBow.UPGRADE)) {
        useItem(upgrade.part).onItem(upgrade.weapon) { upgrade.combine(plr) }

        for (piece in listOf(upgrade.part, upgrade.weapon)) {
            useItem(piece).onNpc(ImportedNpcs.npc(upgrade.smith)) { upgrade.ask(plr, targetNpc.id) }
        }

        item3(upgrade.upgraded) { upgrade.dismantle(plr, index) }
    }
}
