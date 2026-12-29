package game.skill.crafting.armorCrafting

import api.predef.*
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.dialogue.MakeItemDialogue

/**
 * Opens the choice of yak-hide armor to sew.
 */
fun craftYakHideArmor(plr: Player) {
    val ids = YakHideArmor.entries.map { it.id }.toIntArray()
    val labels = YakHideArmor.entries.map { it.label }.toTypedArray()
    plr.overlays.open(object : MakeItemDialogue(ids, labels) {
        override fun make(player: Player, id: Int, index: Int, forAmount: Int) {
            val armor = YakHideArmor.entries[index]
            if (player.inventory.computeAmountForId(YakHideArmor.CURED_HIDE) < armor.hidesItem.amount) {
                player.sendMessage("You need at least ${armor.hidesItem.amount} hides to make this.")
                return
            }
            player.submitAction(CraftArmorActionItem(player, armor, forAmount))
        }
    })
}

useItem(CraftArmorActionItem.NEEDLE_ID).onItem(YakHideArmor.CURED_HIDE) { craftYakHideArmor(plr) }
