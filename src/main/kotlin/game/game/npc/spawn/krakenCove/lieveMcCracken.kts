package game.npc.spawn.krakenCove

import api.predef.*
import api.predef.ext.*
import game.skill.slayer.GuardianWords
import io.luna.game.model.mob.Player

/**
 * Lieve McCracken, the pirate who watches the krakens of the Kraken Cove.
 */
val LIEVE = GuardianWords.LIEVE_MCCRACKEN

/**
 * What a player can ask Lieve.
 */
fun ask(plr: Player) {
    plr.newDialogue().options(
        "Bit early to be drinking, isn't it?", { drinking(it) },
        "Who are you?", { who(it) },
        "So, what's in the cave?", { cave(it) },
        "I'll be, heh, leaving you now...", { leave(it) }).open()
}

/**
 * Lieve loses track of the time.
 */
fun drinking(plr: Player) {
    plr.newDialogue()
        .player("Bit early to be drinking, isn't it?")
        .npc(LIEVE, "Why?! What time *hic* is it?")
        .player("Hmm, I've no idea.")
        .npc(LIEVE, "I can drink to that!")
        .then { ask(it) }.open()
}

/**
 * Lieve tells of her crimes.
 */
fun who(plr: Player) {
    plr.newDialogue()
        .player("Who are you?")
        .npc(LIEVE, "What!? Why I'm the infamous pirate Lieve", "McCracken! You've not heard of me?")
        .player("Hmm, can't say I have.")
        .npc(LIEVE, "I'm wanted in several *hic* kingdoms - murder, armed", "robbery and even *hic* flag desecration!")
        .player("Shouldn't you be in hiding?")
        .npc(LIEVE, "I'm sorry, but *hic* do ya see anyone here?")
        .player("I guess you could call this hiding. If you're some", "famous pirate, where's your ship?")
        .npc(LIEVE, "*hic* My last expedition didn't end too well for my", "boat... or crew *hic*.")
        .then { ask(it) }.open()
}

/**
 * Lieve tells whose krakens they are, and who may kill them.
 */
fun cave(plr: Player) {
    plr.newDialogue()
        .player("So, what's in the cave?")
        .npc(LIEVE, "The fruits o' my labour... and some waterfiends, those", "were a surprise *hic* to be sure, but a welcome one.")
        .player("Umm, fruits?")
        .npc(LIEVE, "Oh, not *hic* actual fruits, silly! A relative o' mine", "wanted a cave full o' Krakens, so here *hic* I am.")
        .player("And why are you so drunk?")
        .npc(LIEVE, "Well, the Krakens destroyed m' ship, killed m' crew,", "the rum it's... all I 'ave left.")
        .player("Sorry about that, so... Can I kill some Krakens?")
        .npc(LIEVE, "If you've been assigned some by a slayer master, I", "don't see *hic* why not.")
        .player("And if I haven't been?")
        .npc(LIEVE, "Then ya can leave m' Krakens *hic* alone.")
        .player("Umm... ok then.")
        .then { ask(it) }.open()
}

/**
 * Lieve has heard that one before.
 */
fun leave(plr: Player) {
    plr.newDialogue()
        .player("I'll be, heh, leaving you now...")
        .npc(LIEVE, "Wow, so original.")
        .open()
}

npc1(LIEVE) { ask(plr) }
