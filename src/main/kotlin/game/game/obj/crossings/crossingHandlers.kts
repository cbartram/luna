package game.obj.crossings

import api.predef.*
import io.luna.game.model.item.Item

for (crossing in AreaCrossing.values()) {
    for (id in crossing.ids) {
        when (crossing.option) {
            1 -> object1(id, { _, _ -> crossing.policy }) { crossing.use(plr, gameObject) }
            4 -> object4(id, { _, _ -> crossing.policy }) { crossing.use(plr, gameObject) }
            else -> throw IllegalStateException("$crossing has no handler for option ${crossing.option}.")
        }
    }
}

for (id in AreaCrossing.UNKAH_PASSES.ids) {
    object2(id, { _, _ -> AreaCrossing.UNKAH_PASSES.policy }) {
        plr.newDialogue()
            .text("The Desert is a VERY Dangerous place. Do not enter if",
                  "you are scared of dying. Beware of high temperatures,", "sand storms, robbers, and slavers.")
            .open()
    }
}

object1(MeiyerditchBoat.BURGH_BOAT) { MeiyerditchBoat.toMeiyerditch(plr) }

for (boat in listOf(17955, 17961)) {
    object1(ImportedObjects.number(boat), { _, _ -> MeiyerditchBoat.POLICY }) { MeiyerditchBoat.toBurgh(plr) }
}

// The hole of the God Wars Dungeon. Players use a rope on it or click to tie one.
val godWarsHole = ImportedObjects.number(26417)
val closed = "The God Wars Dungeon cannot be entered yet."

object1(godWarsHole) { plr.sendMessage(closed) }
useItem(954).onObject(godWarsHole) { plr.sendMessage(closed) }

object1(ImportedObjects.number(WeissBoat.BOAT), { _, _ -> WeissBoat.POLICY }) { WeissBoat.travel(plr) }

// The caves of the Feldip Hills to the hunting ground of the red chinchompas and to the eagles.
for (cave in listOf(19039, 19753)) {
    object1(ImportedObjects.number(cave)) { plr.sendMessage("You can't enter this cave yet.") }
}

// The small fishing net that lies in the Corsair Cove Dungeon.
object1(ImportedObjects.number(674)) {
    if (!plr.inventory.add(Item(303))) {
        plr.sendMessage("You don't have enough inventory space.")
    }
}
