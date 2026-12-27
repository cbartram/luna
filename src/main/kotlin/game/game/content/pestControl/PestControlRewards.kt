package game.content.pestControl

import api.predef.ext.*
import game.content.pestControl.PestControl.commendations
import io.luna.game.model.def.EquipmentDefinition
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.combat.VoidKnightSet

/**
 * What the Void Knights give for commendation points: combat experience on the reward screen of the cache, and the void
 * equipment through a dialogue, because that screen has no room for items. A piece that is gone can be bought again.
 *
 * @author cbartram
 */
object PestControlRewards {

    /**
     * A piece of void equipment and its price in commendation points.
     *
     * @author cbartram
     */
    enum class Piece(val id: Int, val cost: Int) {
        TOP(VoidKnightSet.TOP, 250),
        ROBE(VoidKnightSet.ROBE, 250),
        GLOVES(VoidKnightSet.GLOVES, 150),
        MAGE_HELM(VoidKnightSet.MAGE_HELM, 200),
        RANGER_HELM(VoidKnightSet.RANGER_HELM, 200),
        MELEE_HELM(VoidKnightSet.MELEE_HELM, 200)
    }

    const val TRAIN = "Exchange points for experience."
    private const val EQUIPMENT = "Exchange points for void equipment."

    /**
     * Opens the choice between the two kinds of reward, and hands out the coins that are waiting.
     */
    fun talk(player: Player) {
        if (!PestControl.atOutpost(player.position)) return
        PestControl.claimCoins(player)
        player.sendMessage("You have ${player.commendations} commendation points.")
        player.newDialogue().options(
            TRAIN, { PestControlTraining.show(it) },
            EQUIPMENT, { equipment(it) },
            "Never mind.", { it.overlays.closeWindows() }).open()
    }

    private fun equipment(player: Player) {
        player.newDialogue().options(
            label("Void knight top", Piece.TOP), { confirm(it, Piece.TOP) },
            label("Void knight robe", Piece.ROBE), { confirm(it, Piece.ROBE) },
            label("Void knight gloves", Piece.GLOVES), { confirm(it, Piece.GLOVES) },
            label("A void helm", Piece.MELEE_HELM), { helms(it) },
            "Never mind.", { it.overlays.closeWindows() }).open()
    }

    private fun helms(player: Player) {
        player.newDialogue().options(
            label("Void mage helm", Piece.MAGE_HELM), { confirm(it, Piece.MAGE_HELM) },
            label("Void ranger helm", Piece.RANGER_HELM), { confirm(it, Piece.RANGER_HELM) },
            label("Void melee helm", Piece.MELEE_HELM), { confirm(it, Piece.MELEE_HELM) },
            "Never mind.", { it.overlays.closeWindows() }).open()
    }

    private fun label(name: String, piece: Piece) = "$name (${piece.cost} points)"

    private fun confirm(player: Player, piece: Piece) {
        player.newDialogue().options(
            "Buy the ${Item(piece.id).itemDef.name} for ${piece.cost} points.", {
                it.overlays.closeWindows()
                buy(it, piece)
            },
            "Never mind.", { it.overlays.closeWindows() }).open()
    }

    /**
     * Gives [piece] for its points. The points are only taken if the item is in the inventory.
     */
    fun buy(player: Player, piece: Piece): Boolean {
        if (!PestControl.atOutpost(player.position)) return false
        if (!EquipmentDefinition.ALL.get(piece.id).orElseThrow().meetsAllRequirements(player)) {
            player.sendMessage("You need 42 Attack, Strength, Defence, Hitpoints, Ranged and Magic,")
            player.sendMessage("and 22 Prayer to buy void equipment.")
            return false
        }
        if (player.commendations < piece.cost) {
            player.sendMessage("You need ${piece.cost} commendation points for that. You have ${player.commendations}.")
            return false
        }
        if (!player.inventory.add(Item(piece.id))) {
            player.sendMessage("You need a free inventory slot for that.")
            return false
        }
        player.commendations -= piece.cost
        player.sendMessage("You have ${player.commendations} commendation points left.")
        return true
    }
}
