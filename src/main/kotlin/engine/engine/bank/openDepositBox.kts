package engine.bank

import api.predef.*
import game.obj.crossings.ImportedObjects

/**
 * A set of deposit boxes.
 */
val depositBoxObjects: Set<Int> = setOf(9398) +
    ImportedObjects.named(setOf("Bank Deposit Box"), "Deposit").map { it.id() }

for (id in depositBoxObjects) {
    object1(id) { plr.overlays.open(DepositBoxInterface()) }
}