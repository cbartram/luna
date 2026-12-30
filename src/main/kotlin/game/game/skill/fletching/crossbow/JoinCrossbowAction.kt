package game.skill.fletching.crossbow

import api.predef.*
import api.predef.ext.*
import game.skill.smithing.Smithing
import game.skill.smithing.blurite.Blurite
import io.luna.game.action.impl.ItemContainerAction.InventoryAction
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.block.Animation
import io.luna.util.parser.impl.ImportedNpcs

/**
 * An [InventoryAction] implementation that joins stocks and limbs with a hammer.
 *
 * @author cbartram
 */
class JoinCrossbowAction(plr: Player, private val crossbow: Crossbow, times: Int) : InventoryAction(plr, true, 2, times) {

    override fun add() = listOf(Item(crossbow.unstrung))

    override fun remove() = listOf(Item(crossbow.stock), Item(crossbow.limbs.id))

    override fun executeIf(start: Boolean) =
        when {
            crossbow == Crossbow.BLURITE && !Blurite.canWork(mob) -> false

            mob.fletching.level < crossbow.level -> {
                mob.sendMessage("You need a Fletching level of ${crossbow.level} to make this crossbow.")
                false
            }

            !mob.inventory.contains(Smithing.HAMMER) -> {
                mob.sendMessage("You need a hammer to attach the limbs to the stock.")
                false
            }

            !mob.inventory.containsAll(crossbow.stock, crossbow.limbs.id) -> false
            else -> true
        }

    override fun execute() {
        mob.animation(Animation(ImportedNpcs.animation(crossbow.joinAnimation)))
        mob.sendMessage("You attach the stock to the limbs and create an unstrung crossbow.")
        mob.fletching.addExperience(crossbow.joinExp)
    }
}
