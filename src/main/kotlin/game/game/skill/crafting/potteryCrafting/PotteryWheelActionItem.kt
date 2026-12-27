package game.skill.crafting.potteryCrafting

import api.predef.*
import game.player.Sound
import io.luna.game.action.impl.ItemContainerAction.InventoryAction
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.block.Animation

/**
 * An [InventoryAction] that shapes soft clay into [Unfired] pottery materials.
 *
 * @author lare96
 */
class PotteryWheelActionItem(val plr: Player, val unfired: Unfired, amount: Int) : InventoryAction(plr, true, TICKS, amount) {

    companion object {

        /**
         * The ticks between two items being shaped.
         */
        const val TICKS = 3
    }

    /**
     * Ticks since the last item was shaped.
     */
    private var ticksSinceItem = 0

    override fun executeIf(start: Boolean): Boolean =
        when {
            mob.crafting.level < unfired.level -> {
                plr.sendMessage("You need a Crafting level of ${unfired.level} to make this.")
                false
            }

            else -> true
        }

    /**
     * The animation outlasts one item, and the client ignores a request for an animation it is still playing.
     * Stopping it one tick early lets every item show it.
     */
    override fun onProcess() {
        if (++ticksSinceItem == TICKS - 1) {
            mob.animation(Animation.CANCEL)
        }
    }

    override fun execute() {
        ticksSinceItem = 0
        mob.animation(Animation(894))
        mob.playSound(Sound.POTTERY)
        mob.crafting.addExperience(unfired.shapingExp)
        plr.sendMessage("You mold the clay into ${articleItemName(unfired.firedId)}.")
    }

    override fun add() = listOf(Item(unfired.unfiredId))
    override fun remove() = listOf(Item(1761))
}
