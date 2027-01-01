package game.combat.npcHooks.revenants

import api.predef.*

// Take an uncharged bracelet of ethereum apart.
item4(EthereumBracelet.UNCHARGED) {
    plr.newDialogue()
        .text("You get ${EthereumBracelet.DISMANTLED} revenant ether for the bracelet and lose it.")
        .options("Dismantle it.", {
                     it.overlays.closeWindows()
                     EthereumBracelet.dismantle(it, index)
                 },
                 "Keep it.", { it.overlays.closeWindows() })
        .open()
}
