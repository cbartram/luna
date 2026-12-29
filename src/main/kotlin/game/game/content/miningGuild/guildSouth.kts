package game.content.miningGuild

import api.predef.*
import game.obj.crossings.ImportedObjects
import io.luna.util.parser.impl.ImportedNpcs

/**
 * The people of the newer Mining Guild and Dwarven Mine. Their shops are not open, and the entrances of the Motherlode
 * Mine are closed.
 *
 * @author cbartram
 */

for (entrance in listOf(26654, 30374)) {
    object1(ImportedObjects.number(entrance)) {
        plr.sendMessage("The Motherlode Mine is closed.")
    }
}

/**
 * Each NPC by its Old School number, with what it says.
 */
val GUILD_TALK = mapOf(
    // Guard at the entrance of the Motherlode Mine.
    6561 to listOf("The Motherlode Mine is closed.", "Nobody goes down there for now."),
    // Hura, who has no crossbow parts for sale.
    2785 to listOf("I have nothing to sell at the moment."),
    // Hendor, Yarsul and Belona, the guild's shopkeepers.
    7717 to listOf("The shop isn't open yet."),
    7718 to listOf("The shop isn't open yet."),
    7719 to listOf("I'm not trading yet.", "Mind your step among the rocks."),
    // Utrec, among the rocks of the south.
    7720 to listOf("The rocks down here are new to us.", "Mind which ones you have the skill for."))

for ((oldSchool, lines) in GUILD_TALK) {
    val id = ImportedNpcs.npc(oldSchool)
    npc1(id) {
        plr.newDialogue().npc(id, *lines.toTypedArray()).open()
    }
}
