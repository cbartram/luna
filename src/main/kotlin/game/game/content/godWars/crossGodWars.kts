package game.content.godWars

import api.predef.*
import api.predef.ext.*
import io.luna.game.event.impl.ServerStateChangedEvent.ServerLaunchEvent
import game.obj.crossings.ImportedObjects

// The hole on the surface. Players use a rope on it, or click it, to tie one.
val hole = ImportedObjects.number(GodWarsDungeon.HOLE)
object1(hole) { GodWarsDungeon.climbIn(plr) }
useItem(954).onObject(hole) { GodWarsDungeon.climbIn(plr) }

object1(ImportedObjects.number(GodWarsDungeon.ROPE_OUT)) { GodWarsDungeon.climbOut(plr) }

// The rocks and ropes on the way to Saradomin's camp.
for ((number, rock) in listOf(26373 to GodWarsDungeon.Rock.UPPER, 26377 to GodWarsDungeon.Rock.LOWER)) {
    object1(ImportedObjects.number(number)) { GodWarsDungeon.climbRock(plr, rock) }
    useItem(954).onObject(ImportedObjects.number(number)) { GodWarsDungeon.climbRock(plr, rock) }
}
object1(ImportedObjects.number(26374)) { GodWarsDungeon.climbRope(plr) }

object1(ImportedObjects.number(26518)) { GodWarsDungeon.crossIce(plr) }
object1(ImportedObjects.number(26380)) { GodWarsDungeon.grapple(plr) }
object1(ImportedObjects.number(26461)) { GodWarsDungeon.bandosDoor(plr) }

val generalsDoor = ImportedObjects.number(40419)
object1(generalsDoor) { GodWarsDungeon.GENERALS_DOORS[gameObject.position]?.let { GodWarsDungeon.generalsDoor(plr, it) } }
object3(generalsDoor) { GodWarsDungeon.GENERALS_DOORS[gameObject.position]?.let { GodWarsDungeon.generalsDoor(plr, it) } }

for (frozen in listOf(42840, 42841)) {
    object1(ImportedObjects.number(frozen)) { plr.sendMessage("The door is frozen shut.") }
}

// A kill count is lost by leaving the dungeon.
on(ServerLaunchEvent::class) { world.schedule(5) { GodWarsDungeon.forgetLeavers() } }
