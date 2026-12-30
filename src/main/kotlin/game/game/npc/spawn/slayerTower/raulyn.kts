package game.npc.spawn.slayerTower

import api.predef.*
import api.predef.ext.*
import io.luna.game.model.item.Equipment
import io.luna.util.parser.impl.ImportedNpcs

/**
 * The ghostspeak amulets, plain and charged.
 */
val GHOSTSPEAK_AMULETS = setOf(552, 4250)

/**
 * Raulyn, the ghost who watches the basement of the Slayer Tower. Only the ghostspeak amulet makes him understood.
 */
val RAULYN = ImportedNpcs.npc(5790)

npc1(RAULYN) {
    if (plr.equipment[Equipment.AMULET]?.id !in GHOSTSPEAK_AMULETS) {
        plr.newDialogue()
            .npc(RAULYN, "Wooooo! Ooooooooooohh!")
            .player("Hmm, I wonder if there's something I could use to",
                    "communicate with him.")
            .open()
    } else {
        plr.newDialogue()
            .npc(RAULYN, "Aaah! What are you doing down here!?")
            .player("Hey, keep it down! I've come to slay the monsters", "down here.")
            .npc(RAULYN, "Oh, that's ok then. These vile creatures do make an",
                 "awful racket.")
            .player("Who are you anyway?")
            .npc(RAULYN, "I'm Raulyn, once servant to the great Viggora who",
                 "built this place centuries ago.")
            .open()
    }
}
