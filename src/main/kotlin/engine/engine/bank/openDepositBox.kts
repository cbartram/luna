package engine.bank

import api.predef.*
import game.obj.crossings.ImportedObjects

/**
 * A set of deposit boxes. The mine cart of the Trahaearn mine takes ore to the bank in the same way.
 */
val depositBoxObjects: Set<Int> = setOf(9398) +
    ImportedObjects.named(setOf("Bank Deposit Box", "Bank deposit box", "Mine cart"), "Deposit").map { it.id() }

for (id in depositBoxObjects) {
    object1(id) { plr.overlays.open(DepositBoxInterface()) }
}