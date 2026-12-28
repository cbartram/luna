package game.npc.spawn.godWars

import api.predef.*
import game.npc.spawn.Townsfolk
import io.luna.util.parser.impl.ImportedNpcs

val KNIGHT = 5929

// The knight who lies dying beside the hole of the God Wars Dungeon.
Townsfolk.talk(mapOf(KNIGHT to "Stay away from that hole, traveller. What waits down there is more than you can face."))
