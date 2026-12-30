package game.obj.entrances

import api.predef.*
import game.obj.crossings.ImportedObjects

// The way to the dragon forge, which Dragon Slayer II opens. Luna lacks that quest.
object1(ImportedObjects.number(25341)) { plr.sendMessage("The door is locked.") }

// The anvils of the forge.
object1(ImportedObjects.number(32215)) { plr.sendMessage("To forge items, use a metal bar on the anvil.") }
