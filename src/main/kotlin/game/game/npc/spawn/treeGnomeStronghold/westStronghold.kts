package game.npc.spawn.treeGnomeStronghold

import api.predef.*
import io.luna.util.parser.impl.ImportedNpcs

/*
 * The gnomes of the west of the Stronghold: Meegle, who looks after the terrorbirds, and Eebel, who collects antiques.
 */
val MEEGLE = ImportedNpcs.npc(2571)
val EEBEL = ImportedNpcs.npc(2566)

npc1(MEEGLE) {
    plr.newDialogue()
        .player("So what do you do?")
        .npc(MEEGLE, "I breed terrorbirds.")
        .player("Why are they called terrorbirds?")
        .npc(MEEGLE, "They're supposed to look terrifying, but I think", "they are rather cute.")
        .player("Cute, until one bites your arm off.")
        .npc(MEEGLE, "Oh, they'd never do that. Unless I tell them to,", "of course.")
        .player("I'd better stay on your good side then!")
        .open()
}

npc1(EEBEL) {
    plr.newDialogue()
        .player("Hello?")
        .npc(EEBEL, "Hello there. Can I do anything for you?")
        .player("No, I'm fine. I'm just wandering around.")
        .open()
}
