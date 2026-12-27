package game.npc.spawn.observatory

import api.predef.*
import game.npc.spawn.Townsfolk
import io.luna.util.parser.impl.ImportedNpcs

val SMELLYTOES = 5379
val GREASYCHEEKS = 5378
val CREAKYKNEES = 5380
val CLOTHEARS = 5381

// The goblins who have moved into the houses north east of the Observatory.
Townsfolk.talk(mapOf(SMELLYTOES to "Hey, ids me matesh! You wazsh wiv me in dat pub overy by hill!",
                     GREASYCHEEKS to "Shush! I'm concentrating.",
                     CREAKYKNEES to "I got that lens from the strange metal thing up on the hill. It's cracked now anyway."))

// Clothears sleeps over his fishing rod and has no chat head.
npc1(ImportedNpcs.npc(CLOTHEARS)) {
    plr.newDialogue().text("The little goblin appears to be fast asleep, and yet still fishing...").open()
}
