package game.obj.entrances

import api.predef.*
import game.obj.crossings.ImportedObjects
import io.luna.game.model.Position

// TODO Add the fight of Obor. Only his lair and its gate are on the map.

// Where players stand in front of the gate.
val oborOutside = Position(3095, 9832)

for (id in listOf(29486, 29487)) {
    object1(ImportedObjects.number(id)) { plr.sendMessage("The way to the lair of Obor is not open yet.") }
}

// The way out of the lair, for anyone who stands inside of it.
for (id in listOf(29488, 29489)) {
    object1(ImportedObjects.number(id)) { plr.move(oborOutside) }
    object3(ImportedObjects.number(id)) { plr.move(oborOutside) }
}
object1(ImportedObjects.number(29491)) { plr.sendMessage("Obor is not here yet.") }
