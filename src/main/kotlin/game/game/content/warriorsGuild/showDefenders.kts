package game.content.warriorsGuild

import api.drops.DropTableHandler
import api.predef.*
import api.predef.ext.*
import io.luna.game.model.mob.Player

/**
 * Lets the keeper of [room] look at [defender], so that the cyclopes drop the next one. It counts at once, also for who
 * closes the dialogue.
 */
fun show(plr: Player, room: CyclopsRoom, defender: Defender) {
    val isNew = Defender.show(plr, defender)
    val dialogue = plr.newDialogue().player("Look at this ${defender.label}!")
    val next = defender.next
    when {
        !isNew -> dialogue.npc(room.keeperId, "Very nice, but you have shown that one before.", outlook(plr, room))
        next == null -> dialogue.npc(room.keeperId, "A dragon defender! There is none better.", "Wear it with pride.")
        else -> dialogue.npc(room.keeperId, "Well fought! From now on, the cyclopes",
                             "${placeOf(CyclopsRoom.of(next), room)} can drop",
                             "${addArticle(next.label)} for you.")
    }
    dialogue.open()
}

/**
 * Where [room] is, for somebody who stands at the door of [here].
 */
fun placeOf(room: CyclopsRoom, here: CyclopsRoom): String = when {
    room == here -> "in there"
    room == CyclopsRoom.TOP_FLOOR -> "on the top floor of the guild"
    else -> "in the basement, down the ladder behind the guild,"
}

/**
 * What the cyclopes of [room] have for [plr] now.
 */
fun outlook(plr: Player, room: CyclopsRoom): String {
    val dropped = Defender.droppedFor(plr, room) ?: return "Show me a rune defender first."
    return "The cyclopes can drop ${addArticle(dropped.label)} for you."
}

/**
 * Talks to the keeper of [room], who notices a defender that [plr] has not shown yet.
 */
fun talk(plr: Player, room: CyclopsRoom) {
    val defender = Defender.toShow(plr)
    if (defender != null) {
        show(plr, room, defender)
        return
    }
    val greeting = when (room) {
        CyclopsRoom.TOP_FLOOR -> "Why hello there! I'm Kamfreena. Like the look of my pets?"
        CyclopsRoom.BASEMENT -> "Hello! I'm Lorelai. The strongest cyclopes are in here."
    }
    plr.newDialogue()
        .npc(room.keeperId, greeting, "The door is open to everybody, no tokens needed.")
        .player("What do they drop?")
        .npc(room.keeperId, "Defenders, blades for your other hand.", "Show me each one you get, and they can drop the",
             "next one for you.")
        .npc(room.keeperId, outlook(plr, room))
        .open()
}

for (room in CyclopsRoom.entries) {
    val table = DefenderDropTable(room)
    room.cyclopes.forEach { DropTableHandler.addToNpc(it, table) }

    npc1(room.keeperId) { talk(plr, room) }
    for (defender in Defender.entries) {
        useItem(defender.id).onNpc(room.keeperId) { show(plr, room, defender) }
    }
}
