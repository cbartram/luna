package game.obj.entrances

import api.predef.*
import game.obj.crossings.ImportedObjects
import io.luna.game.model.Position

// TODO Add the fights of Obor and Bryophyta. Only their lairs and gates are on the map.

// Where players stand in front of the two gates.
val oborOutside = Position(3095, 9832)
val bryophytaOutside = Position(3174, 9900)

for (id in listOf(29486, 29487)) {
    object1(ImportedObjects.number(id)) { plr.sendMessage("The way to the lair of Obor is not open yet.") }
}
object1(ImportedObjects.number(32534)) { plr.sendMessage("The way to the lair of Bryophyta is not open yet.") }

// The ways out of the lairs, for anyone who stands inside of one.
for (id in listOf(29488, 29489)) {
    object1(ImportedObjects.number(id)) { plr.move(oborOutside) }
    object3(ImportedObjects.number(id)) { plr.move(oborOutside) }
}
object1(ImportedObjects.number(29491)) { plr.sendMessage("Obor is not here yet.") }
object1(ImportedObjects.number(32535)) { plr.move(bryophytaOutside) }
object3(ImportedObjects.number(32535)) { plr.move(bryophytaOutside) }
