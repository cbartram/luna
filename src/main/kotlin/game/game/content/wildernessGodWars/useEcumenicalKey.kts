package game.content.wildernessGodWars

import api.predef.*
import game.content.godWars.GodWarsDungeon
import game.obj.crossings.ImportedObjects

// The chambers of the generals are not open yet, so a key stays with its owner.
useItem(WildernessGodWars.KEY).onObject(ImportedObjects.number(40419)) {
    GodWarsDungeon.GENERALS_DOORS[gameObject.position]?.let {
        plr.sendMessage("The ${it.title} general's chamber is not open yet.")
    }
}
