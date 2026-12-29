package game.obj.entrances

import api.predef.*
import api.predef.ext.*
import game.obj.crossings.ImportedObjects
import game.skill.agility.shortcut.ShortcutMoves
import io.luna.game.model.Position
import io.luna.util.parser.impl.ImportedNpcs

/**
 * The steps between the kurasks of the Fremennik Slayer Dungeon and the cave of those for a Slayer task.
 */
val STEPS = ImportedObjects.number(29993)

/**
 * The tiles at the north and the south end of the steps.
 */
val STEPS_NORTH = Position(2703, 9991)
val STEPS_SOUTH = Position(2703, 9989)

/**
 * Jelly, the mountain troll who watches the cave above the steps.
 */
val JELLY = ImportedNpcs.npc(7518)

object1(STEPS) {
    val to = if (plr.position.y > gameObject.position.y) STEPS_SOUTH else STEPS_NORTH
    plr.submitAction(ShortcutMoves.climbRocks(plr, plr.position, to))
}

npc1(JELLY) {
    plr.newDialogue()
        .npc(JELLY, "Welcome to Jelly's Kurask cave.")
        .options("Who are you?", {
            plr.newDialogue()
                .player("Who are you?")
                .npc(JELLY, "I am Jelly. When Jelly was just a baby troll, parents left",
                     "him in Slayer cave. But Jelly is strong, Jelly learn to",
                     "survive, and one day Jelly will be a great Slayer master!")
                .open()
        }, "Why is this area private?", {
            plr.newDialogue()
                .player("Why is this area private?")
                .npc(JELLY, "Many humans hunt the Kurasks for their treasures, so no",
                     "Kurasks were left for Jelly. These be Jelly's very own.",
                     "You has to be on a Kurask Slayer task to train up here.")
                .open()
        }, "Thanks, goodbye.", { plr.newDialogue().player("Thanks, goodbye.").open() })
        .open()
}
