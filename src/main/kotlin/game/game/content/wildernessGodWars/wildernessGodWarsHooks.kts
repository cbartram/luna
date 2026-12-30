package game.content.wildernessGodWars

import api.predef.*
import io.luna.util.parser.impl.ImportedNpcs

object1(WildernessGodWars.juttingWall()) { WildernessGodWars.passWall(plr) }

npc1(ImportedNpcs.npc(WildernessGodWars.BOULDER)) { WildernessGodWars.moveBoulder(plr) }
