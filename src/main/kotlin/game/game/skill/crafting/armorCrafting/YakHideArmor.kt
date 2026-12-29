package game.skill.crafting.armorCrafting

import io.luna.game.model.item.Item

/**
 * Armor sewn from cured yak-hide. Cured yak-hide is not a [game.skill.crafting.hideTanning.Hide], so tanners do not
 * handle it.
 *
 * @author cbartram
 */
enum class YakHideArmor(val id: Int,
                        override val level: Int,
                        override val exp: Double,
                        private val hides: Int,
                        val label: String) : SewnArmor {
    BODY(id = 8010,
         level = 46,
         exp = 32.0,
         hides = 2,
         label = "Yak-hide body"),
    LEGS(id = 8012,
         level = 43,
         exp = 32.0,
         hides = 1,
         label = "Yak-hide legs");

    override val armorItem = Item(id)

    override val hidesItem get() = Item(CURED_HIDE, hides)

    override val craftTicks = 3

    companion object {

        /**
         * The cured yak-hide item ID.
         */
        const val CURED_HIDE = 8008
    }
}
