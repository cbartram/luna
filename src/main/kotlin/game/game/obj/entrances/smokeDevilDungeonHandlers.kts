package game.obj.entrances

import api.predef.*
import game.obj.crossings.ImportedObjects

// The crevices on both sides of the room of the thermonuclear smoke devil, whose fight Luna does not have.
for (id in intArrayOf(535, 536)) {
    object1(ImportedObjects.number(id)) { plr.sendMessage("The lair of the thermonuclear smoke devil is not open yet.") }
}
