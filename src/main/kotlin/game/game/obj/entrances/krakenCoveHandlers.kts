package game.obj.entrances

import api.predef.*
import game.obj.crossings.ImportedObjects

// The crevices of the lair of the Kraken, whose fight Luna does not have.
for (id in intArrayOf(537, 538)) {
    object1(ImportedObjects.number(id)) { plr.sendMessage("The lair of the Kraken is not open yet.") }
}
