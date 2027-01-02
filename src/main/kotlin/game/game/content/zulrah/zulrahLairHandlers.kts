package game.content.zulrah

import api.predef.*
import game.combat.npcHooks.zulrah.ZulrahRotation
import game.item.teleport.ZulAndraTeleport
import io.luna.game.model.mob.Player
import io.luna.util.parser.impl.ImportedNpcs

val priestess = ImportedNpcs.npc(2124)

fun collect(plr: Player) {
    val held = ZulrahRetrieval.items(plr)
    if (held.isEmpty()) {
        plr.newDialogue().npc(priestess, "I am not holding anything of yours.").open()
        return
    }
    val fee = ZulrahRetrieval.fee(plr)
    val piles = if (held.size == 1) "one thing" else "${held.size} things"
    if (fee == 0) {
        plr.newDialogue()
            .npc(priestess, "Zulrah spat out $piles of yours.", "Take them, and be more careful.")
            .then { ZulrahRetrieval.giveBack(it) }
            .open()
        return
    }
    plr.newDialogue()
        .npc(priestess, "Zulrah spat out $piles of yours.", "You come here often enough to make an offering.",
             "${numF(fee)} coins, and you can have them back.")
        .options("Pay ${numF(fee)} coins.", {
            it.overlays.closeWindows()
            ZulrahRetrieval.giveBack(it)
        }, "No, thank you.", { it.overlays.closeWindows() })
        .open()
}

npc1(priestess) {
    if (ZulrahRetrieval.items(plr).isNotEmpty()) collect(plr)
    else plr.newDialogue()
        .npc(priestess, "The priestess speaks for all of us. I only row the boat.",
             "If Zulrah takes you, I keep what she spits out.")
        .open()
}
// "Collect" is in the third slot of her menu, and the second one is that of "Attack", which does not count.
npc2(priestess) { collect(plr) }

object1(ZulrahLair.SCROLL) { ZulAndraTeleport.read(plr) }

/**
 * Goes to Zulrah without the boat: `::zulrah [rotation]`, with a rotation from 1 to 4.
 */
cmd("zulrah", RIGHTS_ADMIN) {
    val rotation = if (args.isEmpty()) null else ZulrahRotation.values().getOrNull(asInt(0) - 1)
    when {
        args.isNotEmpty() && rotation == null -> plr.sendMessage("There are ${ZulrahRotation.values().size} rotations.")
        rotation == null -> ZulrahLair.open(plr)
        else -> ZulrahLair.open(plr, rotation)
    }
}
