package game.content.strongholdOfSecurity

import api.predef.*
import game.obj.crossings.ImportedObjects
import io.luna.game.action.impl.ClimbAction
import io.luna.game.model.Direction
import io.luna.game.model.Position
import io.luna.game.model.mob.Player
import io.luna.game.model.`object`.GameObject

/*
 * The ways down into the Stronghold of Security and back, its doors, portals and chests.
 */

/** The tile of Barbarian Village beside the entrance. */
val surface = Position(3081, 3421)

/** The arrivals on the floors, beside their ladders. */
val vaultStart = Position(1859, 5243)
val catacombStart = Position(2042, 5245)
val pitStart = Position(2123, 5252)
val sepulchreStart = Position(2358, 5215)

fun climbTo(plr: Player, obj: GameObject, to: Position, message: String) {
    plr.submitAction(ClimbAction(plr, to, Direction.between(plr.position, obj.position), message))
}

fun way(id: Int, to: Position, message: String) {
    object1(ImportedObjects.number(id)) { climbTo(plr, gameObject, to, message) }
}

way(20790, vaultStart, "You climb down into the Stronghold.")
way(20784, surface, "You climb up the ladder to the surface.")
way(20785, catacombStart, "You climb down the ladder.")
way(19003, vaultStart, "You climb up the ladder.")
way(19004, pitStart, "You climb down the ladder.")
way(19001, surface, "You climb up the rope to the surface.")
way(20782, surface, "You climb up the chain to the surface.")
way(23705, catacombStart, "You climb up the vine.")
way(23703, pitStart, "You climb up the vine.")
way(23706, sepulchreStart, "You climb down the vine.")
way(23921, pitStart, "You climb up the ladder.")
way(23732, surface, "You climb up the chain to the surface.")

for (floor in StrongholdFloor.entries) {
    for (door in floor.doors) {
        object1(ImportedObjects.number(door)) { StrongholdOfSecurity.open(plr, floor, gameObject) }
    }
    object1(ImportedObjects.number(floor.portal)) { StrongholdOfSecurity.usePortal(plr, floor) }
    object1(ImportedObjects.number(floor.chest)) { StrongholdOfSecurity.openChest(plr, floor) }
}

object1(ImportedObjects.number(20788)) {
    plr.sendMessage("You rummage around in the dead explorer's bag.....")
    plr.sendMessage("You don't find anything.")
}

object1(ImportedObjects.number(7054)) {
    plr.sendMessage("The notice thanks those who wrote the security questions of the doors.")
}
