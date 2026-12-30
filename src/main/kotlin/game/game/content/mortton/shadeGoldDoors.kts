package game.content.mortton

import api.predef.*
import game.obj.doors.QuestDoors
import io.luna.game.model.Position
import game.obj.crossings.ImportedObjects
import game.player.Sound

// The gold doors of the Shade catacombs. Gold shade keys are missing, so the one door into the gold wing only lets out,
// and the doors inside of the wing open for whoever is there.
val outer = Position(3507, 9692)

object1(ImportedObjects.number(41210)) {
    if (gameObject.position == outer && plr.position.y >= outer.y) {
        plr.sendMessage("The door seems locked. Perhaps you need a gold key.")
        plr.playSound(Sound.LOCKED)
    } else {
        QuestDoors.crossShadeDoor(plr, gameObject)
    }
}
