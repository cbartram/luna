package game.skill.crafting.battlestaffCrafting

import api.predef.*
import game.skill.crafting.battlestaffCrafting.Battlestaff.Companion.BATTLESTAFF_ITEM
import game.skill.magic.BryophytasStaff
import io.luna.game.action.impl.ItemContainerAction.InventoryAction
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player

/**
 * An [InventoryAction] that joins battlestaves with the essence of Bryophyta. It gives no experience.
 *
 * @author cbartram
 */
class MakeBryophytasStaffAction(val plr: Player, amount: Int) : InventoryAction(plr, true, 3, amount) {

    companion object {

        /**
         * The Crafting level that it takes.
         */
        const val LEVEL = 62
    }

    override fun executeIf(start: Boolean): Boolean {
        if (mob.crafting.level < LEVEL) {
            plr.sendMessage("You need a Crafting level of $LEVEL to make this.")
            return false
        }
        return true
    }

    override fun execute() {
        plr.sendMessage("You infuse the battlestaff with the power of nature.")
    }

    override fun add() = listOf(Item(BryophytasStaff.EMPTY))
    override fun remove() = listOf(Item(BryophytasStaff.ESSENCE), BATTLESTAFF_ITEM)
}
