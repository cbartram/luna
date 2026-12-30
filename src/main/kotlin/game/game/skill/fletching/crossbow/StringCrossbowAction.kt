package game.skill.fletching.crossbow

import api.predef.*
import api.predef.ext.*
import game.player.Sound
import io.luna.game.action.impl.ItemContainerAction.InventoryAction
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.block.Animation
import io.luna.util.parser.impl.ImportedNpcs

/**
 * An [InventoryAction] implementation that strings crossbows.
 *
 * @author cbartram
 */
class StringCrossbowAction(plr: Player, private val crossbow: Crossbow, times: Int) : InventoryAction(plr, true, 2, times) {

    override fun add() = listOf(Item(crossbow.strung))

    override fun remove() = listOf(Item(crossbow.unstrung), Item(Crossbow.STRING))

    override fun executeIf(start: Boolean) =
        when {
            mob.fletching.level < crossbow.level -> {
                mob.sendMessage("You need a Fletching level of ${crossbow.level} to string this crossbow.")
                false
            }

            !mob.inventory.containsAll(Crossbow.STRING, crossbow.unstrung) -> false
            else -> true
        }

    override fun execute() {
        mob.animation(Animation(ImportedNpcs.animation(crossbow.stringAnimation)))
        mob.playSound(Sound.STRING_BOW)
        mob.sendMessage("You add a string to the crossbow.")
        mob.fletching.addExperience(crossbow.stringExp)
    }
}
