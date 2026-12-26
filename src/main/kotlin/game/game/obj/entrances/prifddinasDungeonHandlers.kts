package game.obj.entrances

import api.predef.*
import game.obj.crossings.ImportedObjects

object2(ImportedObjects.number(36201)) { ZalcanoPrison.peek(plr) }

// TODO Add the Gauntlet and the Corrupted Gauntlet. Only their lobby is on the map.
val GAUNTLET = ImportedObjects.number(36084)
object1(GAUNTLET) { plr.sendMessage("The Gauntlet is not open yet.") }
object2(GAUNTLET) { plr.sendMessage("The Corrupted Gauntlet is not open yet.") }
