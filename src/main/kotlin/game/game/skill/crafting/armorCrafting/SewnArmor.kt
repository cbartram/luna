package game.skill.crafting.armorCrafting

import io.luna.game.model.item.Item

/**
 * Armor that is sewn from hides with a needle and thread by [CraftArmorActionItem].
 *
 * @author cbartram
 */
interface SewnArmor {

    /**
     * The Crafting level needed to sew this.
     */
    val level: Int

    /**
     * The Crafting experience for sewing this.
     */
    val exp: Double

    /**
     * The sewn item.
     */
    val armorItem: Item

    /**
     * The hides that one item uses, or `null` if it is not sewn from hides alone.
     */
    val hidesItem: Item?

    /**
     * The ticks between two of this armor being made.
     */
    val craftTicks: Int
}
