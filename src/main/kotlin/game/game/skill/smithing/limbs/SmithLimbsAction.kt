package game.skill.smithing.limbs

import api.predef.*
import api.predef.ext.*
import game.player.Animations
import game.player.Sound
import game.skill.smithing.Smithing
import game.skill.smithing.blurite.Blurite
import io.luna.game.action.impl.ItemContainerAction.InventoryAction
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.dialogue.MakeItemDialogue
import io.luna.game.model.mob.interact.InteractionPolicy
import io.luna.game.model.`object`.GameObject
import io.luna.net.client.ClientPacketValidator

/**
 * An [InventoryAction] implementation that smiths crossbow limbs on an anvil.
 *
 * @author cbartram
 */
class SmithLimbsAction(plr: Player, private val limbs: Limbs, times: Int, private val anvil: GameObject) :
    InventoryAction(plr, true, limbs.ticks, times) {

    companion object {

        /**
         * Asks [plr] how many [limbs] to make on [anvil].
         */
        fun open(plr: Player, limbs: Limbs, anvil: GameObject) {
            plr.overlays.open(object : MakeItemDialogue(limbs.id) {
                override fun make(plr: Player, id: Int, index: Int, forAmount: Int) =
                    plr.submitAction(SmithLimbsAction(plr, limbs, forAmount, anvil))
            })
        }
    }

    override fun executeIf(start: Boolean): Boolean = when {
        !ClientPacketValidator.reaches(mob, anvil, InteractionPolicy.STANDARD_SIZE) -> false

        limbs == Limbs.BLURITE && !Blurite.canWork(mob) -> false

        mob.smithing.level < limbs.level -> {
            mob.sendMessage("You need a Smithing level of ${limbs.level} to make this.")
            false
        }

        !mob.inventory.contains(Smithing.HAMMER) -> {
            mob.sendMessage("You need a hammer to smith items.")
            false
        }

        else -> true
    }

    override fun execute() {
        mob.playSound(Sound.ANVIL_4)
        mob.animation(Animations.SMITH)
        mob.sendMessage("You make the ${itemName(limbs.id)}.")
        mob.smithing.addExperience(limbs.exp)
    }

    override fun add() = listOf(Item(limbs.id))

    override fun remove() = listOf(Item(limbs.bar))
}
