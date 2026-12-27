package game.skill.herblore.makePotion

import api.predef.*
import game.player.Sound
import io.luna.game.action.impl.ItemContainerAction.InventoryAction
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player

/**
 * An [InventoryAction] that will mix a [MixedPotion].
 *
 * @author cbartram
 */
class MixedPotionActionItem(plr: Player,
                            private val potion: MixedPotion,
                            makeTimes: Int) : InventoryAction(plr, true, 2, makeTimes) {

    override fun executeIf(start: Boolean) =
        when {
            mob.herblore.level < potion.level -> {
                mob.sendMessage("You need a Herblore level of ${potion.level} to make this potion.")
                false
            }
            else -> true
        }

    override fun execute() {
        mob.sendMessage(potion.message)
        mob.animation(MakePotionActionItem.ANIMATION)
        mob.playSound(Sound.GRIND)
        mob.herblore.addExperience(potion.exp)
    }

    override fun add() = listOf(Item(potion.product))

    override fun remove() = potion.materials
}
