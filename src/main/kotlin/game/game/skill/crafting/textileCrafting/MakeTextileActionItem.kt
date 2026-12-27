package game.skill.crafting.textileCrafting

import api.predef.*
import game.content.randomEvents.RandomEvents
import game.player.Sound
import io.luna.game.action.impl.ItemContainerAction.InventoryAction
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.block.Animation

/**
 * Converts textile ingredients using the native inventory action. Lost City's wool and flax
 * spinning entry points offer general random events before starting, once per submitted batch.
 * Other textile recipes retain their ordinary conversion behavior without an invented event hook.
 *
 * @author lare96
 */
class MakeTextileActionItem(val plr: Player, val textile: Textile, amount: Int) : InventoryAction(plr, true, TICKS, amount) {

    companion object {

        /**
         * The ticks between two items on a spinning wheel or a loom.
         */
        const val TICKS = 3
    }

    /**
     * Ticks since the last item was made.
     */
    private var ticksSinceItem = 0

    override fun executeIf(start: Boolean): Boolean =
        when {
            mob.crafting.level < textile.level -> {
                plr.sendMessage("You need a Crafting level of ${textile.level} to make this.")
                false
            }

            start && (textile == Textile.BALL_OF_WOOL || textile == Textile.BOWSTRING) &&
                RandomEvents.offerProduction(mob, remove()) -> false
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
        if (textile.type == TextileType.SPINNING_WHEEL) mob.playSound(Sound.SPINNING)
        mob.crafting.addExperience(textile.exp)
        plr.sendMessage("You make ${articleItemName(textile.processedItem.id)}.")
    }

    override fun add() = listOf(textile.processedItem)
    override fun remove() = listOf(textile.rawItem)
}
