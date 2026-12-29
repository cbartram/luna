package game.obj.entrances

import api.predef.*
import game.npc.spawn.Townsfolk
import game.obj.crossings.ImportedObjects

// The entrance to the Royal Titans, whose fight Luna lacks.
val TITANS_TUNNEL = ImportedObjects.number(55986)

object1(TITANS_TUNNEL) { plr.sendMessage("The lair beyond this tunnel is not open yet.") }
object2(TITANS_TUNNEL) { plr.sendMessage("The lair beyond this tunnel is not open yet.") }
object3(TITANS_TUNNEL) { plr.sendMessage("The lair beyond this tunnel is not open yet.") }

// Pieve, who watches the upper skeletal wyverns.
Townsfolk.talk(mapOf(6801 to "Only those sent by a Slayer master may attack the wyverns up here."))
