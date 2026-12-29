package game.skill.woodcutting.woodcuttingStump

import api.predef.*
import game.skill.smithing.Smithing
import io.luna.game.action.impl.ItemContainerAction.InventoryAction
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.block.Animation

/**
 * An [InventoryAction] that builds Neitiznot shields on the woodcutting stump.
 *
 * @author cbartram
 */
class NeitiznotShieldActionItem(private val plr: Player,
                                amount: Int) : InventoryAction(plr, true, WoodcuttingStump.TICKS, amount) {

    override fun executeIf(start: Boolean): Boolean {
        if (mob.woodcutting.level < WoodcuttingStump.LEVEL) {
            plr.sendMessage("You need a Woodcutting level of ${WoodcuttingStump.LEVEL} to make a shield.")
            return false
        }
        if (Smithing.HAMMER !in mob.inventory) {
            plr.sendMessage("You need a hammer to make a shield.")
            return false
        }
        if (mob.inventory.computeAmountForId(WoodcuttingStump.ARCTIC_PINE_LOGS) < 2 ||
            WoodcuttingStump.BRONZE_NAIL !in mob.inventory || WoodcuttingStump.ROPE !in mob.inventory) {
            plr.sendMessage("You need two arctic pine logs, a bronze nail and a rope to make a shield.")
            return false
        }
        return true
    }

    override fun execute() {
        mob.animation(Animation(898))
        mob.crafting.addExperience(WoodcuttingStump.SHIELD_EXP)
        plr.sendMessage("You make a Neitiznot shield.")
    }

    override fun add() = listOf(Item(WoodcuttingStump.NEITIZNOT_SHIELD))

    override fun remove() = listOf(Item(WoodcuttingStump.ARCTIC_PINE_LOGS, 2),
                                   Item(WoodcuttingStump.BRONZE_NAIL),
                                   Item(WoodcuttingStump.ROPE))
}
