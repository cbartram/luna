package game.content.fremennikIsles

import api.predef.*
import api.predef.ext.*
import game.obj.crossings.ImportedObjects
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.overlay.NumberInput
import io.luna.util.parser.impl.ImportedNpcs

/**
 * Mawnis Burowgar, as he is after the quest.
 */
val mawnis = ImportedNpcs.npc(1879)

/**
 * Thakkrad Sigmundson, who cures yak-hides.
 */
val thakkrad = ImportedNpcs.npc(1881)

npc1(mawnis) {
    val id = targetNpc.id
    plr.newDialogue()
        .npc(id, "Welcome to Neitiznot. What can I do for you?")
        .options("Have you got any more of those helms?", { p ->
            p.newDialogue()
                .player("Have you got any more of those helms?")
                .npc(id, "I can let you have one for ${FremennikIsles.HELM_PRICE} coins.")
                .options("Very well, I accept.", { buyer ->
                    buyer.overlays.open(object : NumberInput() {
                        override fun input(player: Player, value: Int) {
                            if (value > 0) FremennikIsles.sellHelms(player, value)
                        }
                    })
                }, "That's too much for a helm.", { it.newDialogue().player("That's too much for a helm.").open() })
                .open()
        }, "Nothing, thank you.", { it.newDialogue().player("Nothing, thank you.").open() })
        .open()
}

/**
 * Asks [plr] how many yak-hides Thakkrad is to cure.
 */
fun offerCuring(plr: Player, npc: Int) {
    plr.newDialogue()
        .npc(npc, "I will cure yak-hide for a fee of ${FremennikIsles.CURING_FEE} coins per hide.")
        .options("Cure all my hides.", {
            it.overlays.closeWindows()
            FremennikIsles.cure(it, Int.MAX_VALUE)
        }, "Cure one hide.", {
            it.overlays.closeWindows()
            FremennikIsles.cure(it, 1)
        }, "Cure no hide.", { it.newDialogue().player("Not today, thank you.").open() },
        "Can you cure any other type of leather?", {
            it.newDialogue()
                .player("Can you cure any other type of leather?")
                .npc(npc, "Other types of leather? Why would you need any other type of leather?")
                .player("I'll take that as a no then.").open()
        })
        .open()
}

npc1(thakkrad) { offerCuring(plr, targetNpc.id) }
npc2(thakkrad) { offerCuring(plr, targetNpc.id) }

// The north eastern mouth of the cave lets people out only, and the one in the middle leads nowhere.
object1(ImportedObjects.number(21584)) {
    plr.sendMessage("The way in is blocked from the other side. There is another mouth to the west.")
}
object1(ImportedObjects.number(21586)) { plr.sendMessage("The cave ends after a few steps.") }

object1(ImportedObjects.number(21394)) { plr.sendMessage("You ring the bell. Nobody seems to be alarmed.") }
object1(ImportedObjects.number(21299)) { plr.sendMessage("The king's chest is locked.") }
