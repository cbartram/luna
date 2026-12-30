package game.content.dorgeshKaan

import api.predef.*
import game.content.quests.Quest
import game.content.quests.QuestGates
import game.obj.crossings.ImportedObjects
import game.obj.entrances.Entrances

// The door in the mine of the cave goblins, which opens for those who have made peace with them.
for (id in listOf(6919, 6920)) object1(ImportedObjects.number(id)) {
    if (QuestGates.passes(plr, Quest.LOST_TRIBE)) Entrances.travel(plr, DorgeshKaan.city, "You go through the door.", 1)
    else plr.sendMessage("The cave goblins only let friends into their city. Finish The Lost Tribe first.")
}

// The bone door of the city, back to the mine.
object1(ImportedObjects.number(22945)) {
    Entrances.travel(plr, DorgeshKaan.mine, "You go through the bone door.", 1)
}

// The long ladder from the caves ends above in a ladder top.
object1(ImportedObjects.number(22666)) {
    Entrances.travel(plr, DorgeshKaan.cavesBelowLadder, "You climb down the ladder.", 2, animation = 827)
}

// The tunnel between the caves and the Kalphite Lair.
for (id in listOf(22656, 22657)) object1(ImportedObjects.number(id)) {
    plr.sendMessage("The tunnel is blocked. This way is not open yet.")
}
