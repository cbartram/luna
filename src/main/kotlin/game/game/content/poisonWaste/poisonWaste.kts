package game.content.poisonWaste

import api.predef.*
import io.luna.util.parser.impl.ImportedNpcs
import game.obj.crossings.ImportedObjects
import io.luna.game.model.mob.dialogue.Expression

/* Broken Handz and his telescope on the island of the Poison Waste. */
val brokenHandz = ImportedNpcs.npc(2041)

npc1(brokenHandz) {
    plr.newDialogue()
        .npc(brokenHandz, Expression.HAPPY, "If you'd like to see someone fighting Zulrah, feel free",
             "to borrow my telescope.")
        .options("What do you mean?", {
            it.newDialogue()
                .player("What do you mean?")
                .npc(brokenHandz, "Zulrah, the giant snake. Its lair is deep in the swamp, so",
                     "I've set up a telescope so I can watch people fighting it.")
                .player("Thanks.")
                .open()
        }, "Thanks.", {
            it.newDialogue().player("Thanks.").open()
        })
        .open()
}

object1(ImportedObjects.number(11702)) {
    plr.sendMessage("The swamp gas is too thick to make anything out.")
}
