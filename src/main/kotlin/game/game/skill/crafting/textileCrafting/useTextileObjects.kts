package game.skill.crafting.textileCrafting

import api.predef.*
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.dialogue.MakeItemDialogue

/**
 * Registers the objects of [type] with [itemArray] for object clicking and using an item on an object.
 */
fun register(type: TextileType, itemArray: IntArray, labels: Array<String>? = null) {
    registerObjectClick(type.objectIds, itemArray, labels)
    registerUseItemOnObject(type)
}

/**
 * Registers an object click.
 */
fun registerObjectClick(objectList: Set<Int>, itemArray: IntArray, labels: Array<String>?) {
    objectList.forEach {
        object2(it) {
            plr.overlays.open(object : MakeItemDialogue(itemArray, labels) {
                override fun make(player: Player, id: Int, index: Int, forAmount: Int) {
                    val recipes = Textile.PROCESSED_IDS_TO_TEXTILES[id].orEmpty()
                    val textile = recipes.firstOrNull { player.inventory.contains(it.rawItem) } ?: recipes.firstOrNull()
                    if (textile != null) {
                        plr.submitAction(MakeTextileActionItem(player, textile, forAmount))
                    }
                }
            })
        }
    }
}

/**
 * Registers using an item on an object, for only the textiles made with [type].
 */
fun registerUseItemOnObject(type: TextileType) {
    Textile.RAW_IDS_TO_TEXTILES.forEach { (rawId, all) ->
        val textiles = all.filter { it.type == type }
        if (textiles.isEmpty()) {
            return@forEach
        }
        type.objectIds.forEach {
            useItem(rawId).onObject(it) {
                plr.overlays.open(object : MakeItemDialogue(*textiles.map { it.processedItem.id }.toIntArray()) {
                    override fun make(player: Player, id: Int, index: Int, forAmount: Int) {
                        plr.submitAction(MakeTextileActionItem(player, textiles[index], forAmount))
                    }
                })
            }
        }
    }
}

// Register both loom and spinning wheel objects here.
register(TextileType.SPINNING_WHEEL, Textile.SPINNING_WHEEL_PROCESSED_IDS, Textile.SPINNING_WHEEL_LABELS)
register(TextileType.LOOM, Textile.LOOM_PROCESSED_IDS)