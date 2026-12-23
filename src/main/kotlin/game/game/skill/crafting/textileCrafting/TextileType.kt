package game.skill.crafting.textileCrafting

import game.obj.crossings.ImportedObjects

/**
 * Represents the source of the textile.
 *
 * @author lare96
 */
enum class TextileType(val objectIds: Set<Int>) {
    LOOM(objectIds = setOf(787, 8717)),
    SPINNING_WHEEL(objectIds = setOf(2644, 4309, 8748) +
        ImportedObjects.named(setOf("Spinning wheel"), "Spin").map { it.id() })
}