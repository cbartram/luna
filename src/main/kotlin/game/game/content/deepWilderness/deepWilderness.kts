package game.content.deepWilderness

import api.predef.*
import game.obj.crossings.ImportedObjects

/* The entrances of caves that nobody can go down into. */
for (entrance in listOf(678, 26762, 31556, 40388, 40390, 46995, 47140, 47175)) {
    object1(ImportedObjects.number(entrance)) { plr.sendMessage("The way down is blocked.") }
}
