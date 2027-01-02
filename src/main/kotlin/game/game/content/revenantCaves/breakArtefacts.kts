package game.content.revenantCaves

import api.predef.*

// A chisel breaks an artefact into revenant ether.
for (artefact in AncientArtefact.entries.filter { AncientArtefacts.etherFrom(it) > 0 }) {
    useItem(AncientArtefacts.CHISEL).onItem(artefact.id) {
        // Either of the two can be the one that was used on the other.
        val index = if (usedItemId == AncientArtefacts.CHISEL) targetItemIndex else usedItemIndex
        plr.newDialogue()
            .text("Break it into ${AncientArtefacts.etherFrom(artefact)} revenant ether? You lose the artefact.")
            .options("Break it.", {
                         it.overlays.closeWindows()
                         AncientArtefacts.breakApart(it, index, artefact)
                     },
                     "Keep it.", { it.overlays.closeWindows() })
            .open()
    }
}
