package game.content.obor

import api.drops.DropTableHandler
import api.predef.*
import game.content.giantLairs.GiantKeyDropTable
import game.content.privateLair.LairCopy
import game.obj.crossings.ImportedObjects

/**
 * The hill giants, of which each can have the key to the lair of their boss.
 */
val hillGiant = 117

// The gate to the lair.
for (id in listOf(29486, 29487)) {
    object1(ImportedObjects.number(id)) { OborLair.knock(plr) }
}

// The gate inside, which can also be left without a question.
for (id in listOf(29488, 29489)) {
    object1(ImportedObjects.number(id)) { OborLair.exit(plr) }
    object3(ImportedObjects.number(id)) { OborLair.exit(plr, quick = true) }
}

// The rocks between the ledge and the pit.
object1(ImportedObjects.number(29491)) {
    RockClimb.start(plr, LairCopy.of(plr)?.real(plr.position) ?: plr.position)
}

val chest = ImportedObjects.number(56380)
object1(chest) { OborLair.search(plr, gameObject) }
useItem(OborLair.GIANT_KEY).onObject(chest) { OborLair.search(plr, gameObject) }

DropTableHandler.addToNpc(hillGiant, GiantKeyDropTable(OborLair.GIANT_KEY, OborLair.KEY_RATE, OborLair.WILDERNESS_KEY_RATE))
