package game.item.teleport

import api.predef.*
import game.skill.magic.Magic
import io.luna.game.action.impl.ItemContainerAction.InventoryAction
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.block.Animation

/**
 * Makes teleport tablets: the runes of the spell are cached in soft clay. It takes the spell's Magic level and gives
 * its experience, on any spellbook. A staff stands in for its runes as it does when casting.
 *
 * @author cbartram
 */
class MakeTeleportTabletAction(plr: Player, val tablet: TeleportTablet, amount: Int) :
    InventoryAction(plr, true, TICKS, amount) {

    companion object {

        /**
         * The ticks between two tablets.
         */
        const val TICKS = 4

        /**
         * The soft clay item id.
         */
        const val SOFT_CLAY = 1761

        /**
         * The player working the clay.
         */
        private val ANIMATION = Animation(833)
    }

    /**
     * What the next tablet takes.
     */
    private var materials: List<Item> = emptyList()

    override fun executeIf(start: Boolean): Boolean {
        if (!mob.inventory.contains(SOFT_CLAY)) {
            mob.sendMessage("You need some soft clay to make a tablet.")
            return false
        }
        if (!tablet.mayUse(mob)) {
            return false
        }
        val runes = Magic.checkRequirements(mob, tablet.spell.level, tablet.spell.requirements) ?: return false
        materials = runes + Item(SOFT_CLAY)
        return true
    }

    override fun execute() {
        mob.animation(ANIMATION)
        mob.magic.addExperience(tablet.spell.xp)
    }

    override fun remove() = materials

    override fun add() = listOf(Item(tablet.id))
}
