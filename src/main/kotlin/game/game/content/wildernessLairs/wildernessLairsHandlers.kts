package game.content.wildernessLairs

import api.predef.*
import api.predef.ext.*
import game.content.wildernessLairs.WildernessLairs.DEN_EXITS
import game.content.wildernessLairs.WildernessLairs.ENTRANCES
import game.content.wildernessLairs.WildernessLairs.ESCAPE_POINTS
import game.content.wildernessLairs.WildernessLairs.EXITS
import game.obj.crossings.ImportedObjects
import io.luna.game.event.impl.LoginEvent

WildernessLairs.initialize()

/* One handler for each kind of object, which looks up the way by the tile of the object that was used. */
for ((id, ways) in ENTRANCES.groupBy { it.id }) {
    object1(ImportedObjects.number(id)) {
        ways.find { it.obj == gameObject.position }?.let { WildernessLairs.enter(plr, it) }
    }
}

val denExits = DEN_EXITS.groupBy({ it.id }, { it.obj })

for (id in (EXITS.map { it.id } + denExits.keys).distinct()) {
    object1(ImportedObjects.number(id)) {
        val way = EXITS.find { it.id == id && it.obj == gameObject.position }
        if (way != null) {
            plr.move(way.to)
        } else if (gameObject.position in denExits[id].orEmpty()) {
            plr.move(ESCAPE_POINTS.random())
        }
    }
}

object1(ImportedObjects.number(WildernessLairs.PASSAGE)) { plr.move(WildernessLairs.throughPassage(plr)) }

on(LoginEvent::class) { WildernessLairs.login(plr) }
