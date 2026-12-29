package game.skill.woodcutting.woodcuttingStump

import api.predef.*
import game.skill.woodcutting.cutTree.Axe
import io.luna.game.action.impl.ItemContainerAction.InventoryAction
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player

/**
 * An [InventoryAction] that splits arctic pine logs on the woodcutting stump.
 *
 * @author cbartram
 */
class SplitLogActionItem(private val plr: Player,
                         amount: Int) : InventoryAction(plr, true, WoodcuttingStump.TICKS, amount) {

    override fun executeIf(start: Boolean) =
        when {
            mob.woodcutting.level < WoodcuttingStump.LEVEL -> {
                plr.sendMessage("You need a Woodcutting level of ${WoodcuttingStump.LEVEL} to split logs.")
                false
            }

            Axe.computeAxeType(mob) == null -> {
                plr.sendMessage("You need an axe to split logs.")
                false
            }

            else -> true
        }

    override fun execute() {
        Axe.computeAxeType(mob)?.let { mob.animation(it.animation) }
        mob.woodcutting.addExperience(WoodcuttingStump.SPLIT_EXP)
        plr.sendMessage("You split the log.")
    }

    override fun add() = listOf(Item(WoodcuttingStump.SPLIT_LOG))

    override fun remove() = listOf(Item(WoodcuttingStump.ARCTIC_PINE_LOGS))
}
