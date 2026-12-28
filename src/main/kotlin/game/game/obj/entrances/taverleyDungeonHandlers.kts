package game.obj.entrances

import api.predef.*
import game.obj.crossings.ImportedObjects

// TODO Add the lair of Cerberus. Only the way to it is on the map.
for (id in listOf(26567, 26568, 26569)) {
    object1(ImportedObjects.number(id)) { plr.sendMessage("The way to the lair of Cerberus is not open yet.") }
}
