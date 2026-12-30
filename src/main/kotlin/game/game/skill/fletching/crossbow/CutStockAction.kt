package game.skill.fletching.crossbow

import api.predef.*
import api.predef.ext.*
import game.player.Animations
import game.player.Sound
import io.luna.game.action.ActionState
import io.luna.game.action.impl.ItemContainerAction.InventoryAction
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.block.Animation

/**
 * An [InventoryAction] implementation that cuts crossbow stocks from logs. The animation starts when the action does,
 * the first stock comes two ticks later, then one every three ticks.
 *
 * @author cbartram
 */
class CutStockAction(plr: Player, private val crossbow: Crossbow, times: Int) : InventoryAction(plr, false, 2, times) {

    companion object {

        /**
         * Cuts [times] stocks for [crossbow], or tells [plr] which level that needs.
         */
        fun start(plr: Player, crossbow: Crossbow, times: Int) {
            if (plr.fletching.level < crossbow.level) {
                plr.newDialogue().text(levelMessage(crossbow)).open()
            } else {
                plr.submitAction(CutStockAction(plr, crossbow, times))
            }
        }

        /**
         * The message shown when cutting the stock of [crossbow] is above the player's Fletching level.
         */
        fun levelMessage(crossbow: Crossbow): String =
            "You need a Fletching skill of ${crossbow.level} or above to make ${articleItemName(crossbow.stock)}."
    }

    /**
     * If the cutting animation was started.
     */
    private var animating = false

    override fun add() = listOf(Item(crossbow.stock))

    override fun remove() = listOf(Item(crossbow.log))

    override fun executeIf(start: Boolean) =
        when {
            mob.fletching.level < crossbow.level -> {
                mob.sendMessage(levelMessage(crossbow))
                false
            }

            !start && executions > 0 && !mob.inventory.contains(crossbow.log) -> {
                mob.sendMessage("You have run out of ${itemName(crossbow.log).lowercase()}.")
                false
            }

            else -> {
                if (start) {
                    mob.animation(Animations.CUT_LOG)
                    animating = true
                }
                true
            }
        }

    override fun execute() {
        mob.sendMessage("You carefully cut the wood into a crossbow stock.")
        mob.playSound(Sound.FLETCH)
        mob.animation(Animations.CUT_LOG)
        mob.fletching.addExperience(crossbow.stockExp)
        delay = 3
    }

    override fun onFinished() {
        // Only a finished run stops the animation; an interrupting action may have just set its own.
        if (animating && state == ActionState.COMPLETED) {
            mob.animation(Animation.CANCEL)
        }
    }
}
