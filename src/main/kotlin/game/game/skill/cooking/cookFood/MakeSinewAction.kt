package game.skill.cooking.cookFood

import api.predef.*
import api.predef.ext.*
import game.player.Animations
import game.player.Sound
import io.luna.game.action.impl.ItemContainerAction.InventoryAction
import io.luna.game.model.EntityState
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.interact.InteractionPolicy
import io.luna.game.model.`object`.GameObject

/**
 * An [InventoryAction] implementation that dries raw meat on a range into sinew, which is spun into crossbow strings.
 *
 * @author cbartram
 */
class MakeSinewAction(plr: Player, private val meat: Int, private val range: GameObject, times: Int) :
    InventoryAction(plr, true, 1, times) {

    companion object {

        /**
         * The sinew identifier.
         */
        const val SINEW = 8113

        /**
         * The raw meats that give sinew: beef and bear meat.
         */
        val MEATS = setOf(2132, 2136)
    }

    override fun add() = listOf(Item(SINEW))

    override fun remove() = listOf(Item(meat))

    override fun executeIf(start: Boolean) = range.state == EntityState.ACTIVE &&
        world.collisionManager.reached(mob, range, InteractionPolicy.STANDARD_SIZE)

    override fun execute() {
        mob.animation(Animations.RANGE_COOKING)
        mob.playSound(Sound.FRY)
        mob.sendMessage("You dry the meat into sinew.")
        mob.cooking.addExperience(3.0)
    }
}
