package game.skill.smithing.blurite

import api.predef.*
import api.predef.ext.*
import game.player.Animations
import game.player.Sound
import io.luna.game.action.impl.ItemContainerAction.InventoryAction
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.block.Animation
import io.luna.game.model.mob.interact.InteractionPolicy
import io.luna.game.model.`object`.GameObject
import io.luna.net.client.ClientPacketValidator

/**
 * An [InventoryAction] implementation that smelts blurite ore into bars, one every four ticks.
 *
 * @author cbartram
 */
class SmeltBluriteAction(plr: Player, private val furnace: GameObject, times: Int) : InventoryAction(plr, true, 4, times) {

    /**
     * Ticks since the last bar.
     */
    private var ticksSinceBar = 0

    override fun executeIf(start: Boolean): Boolean = when {
        !ClientPacketValidator.reaches(mob, furnace, InteractionPolicy.STANDARD_SIZE) -> false
        !Blurite.canWork(mob) -> false

        mob.smithing.level < Blurite.SMELT_LEVEL -> {
            mob.sendMessage("You need a Smithing level of ${Blurite.SMELT_LEVEL}.")
            false
        }

        else -> true
    }

    /**
     * The animation outlasts one bar, and the client ignores a request for an animation it is still playing. Stopping it
     * one tick early lets every bar show it.
     */
    override fun onProcess() {
        if (++ticksSinceBar == 3) {
            mob.animation(Animation.CANCEL)
        }
    }

    override fun execute() {
        ticksSinceBar = 0
        mob.playSound(Sound.FURNACE)
        mob.animation(Animations.SMELT)
        mob.smithing.addExperience(Blurite.SMELT_EXP)
        mob.sendMessage("You smelt the blurite ore in the furnace.")
        mob.sendMessage("You retrieve a bar of blurite.")
    }

    override fun add() = listOf(Item(Blurite.BAR))

    override fun remove() = listOf(Item(Blurite.ORE))
}
