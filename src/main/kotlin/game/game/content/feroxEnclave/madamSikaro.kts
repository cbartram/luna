package game.content.feroxEnclave

import api.predef.*
import game.obj.crossings.ImportedObjects
import io.luna.game.model.Position
import io.luna.game.model.mob.Player
import io.luna.util.parser.impl.ImportedNpcs

/**
 * Madam Sikaro in the dungeon under the enclave.
 */
val SIKARO = ImportedNpcs.npc(11991)

/**
 * Where the stairs of the Old Nite lead, beside the opening out of the dungeon.
 */
val DUNGEON_LANDING = Position(3164, 10043)

/**
 * Where the opening leads, beside the stairs of the Old Nite.
 */
val STAIRS_LANDING = Position(3152, 3643)

/**
 * Madam Sikaro tells [plr] what her work takes, and offers it if they carry the pieces.
 */
fun talkToSikaro(plr: Player) {
    val dialogue = plr.newDialogue()
    when {
        !VoidwakerAssembly.hasPieces(plr) -> dialogue.npc(
            SIKARO, "A broken sword of great power sleeps in the Wilderness.",
            "Bring me its blade, its hilt and its gem, with 500,000 coins,", "and I will make it whole.")
        !VoidwakerAssembly.hasFee(plr) -> dialogue.npc(
            SIKARO, "You have all three pieces. My work still costs", "500,000 coins. Come back when you carry them.")
        else -> dialogue.npc(
            SIKARO, "You have all three pieces. I can join them", "for 500,000 coins. Shall I?")
            .options("Yes, make it whole.", { assembleFor(it) },
                     "Not now.", { it.newDialogue().player("Not now.").open() })
    }
    dialogue.open()
}

/**
 * Madam Sikaro joins the pieces of [plr], if they still carry all of them and the fee.
 */
fun assembleFor(plr: Player) {
    if (VoidwakerAssembly.assemble(plr)) {
        plr.newDialogue()
            .text("Madam Sikaro fits the pieces together and hands you the Voidwaker.")
            .open()
    }
}

npc1(SIKARO) { talkToSikaro(plr) }

for (piece in VoidwakerAssembly.PIECES) {
    useItem(piece).onNpc(SIKARO) { talkToSikaro(plr) }
}

for ((first, second) in listOf(VoidwakerAssembly.BLADE to VoidwakerAssembly.HILT,
                               VoidwakerAssembly.BLADE to VoidwakerAssembly.GEM,
                               VoidwakerAssembly.HILT to VoidwakerAssembly.GEM)) {
    useItem(first).onItem(second) {
        plr.sendMessage("These will not hold together by your hand. Somebody with the right skill might join them.")
    }
}

object1(ImportedObjects.number(39647)) { plr.move(DUNGEON_LANDING) }

object1(ImportedObjects.number(39648)) { plr.move(STAIRS_LANDING) }
