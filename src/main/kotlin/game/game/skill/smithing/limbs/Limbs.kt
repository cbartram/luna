package game.skill.smithing.limbs

import game.skill.smithing.BarType
import game.skill.smithing.blurite.Blurite

/**
 * The limbs of a crossbow, each smithed from one bar.
 *
 * @property bar The identifier of the bar that they are made of.
 * @property level The Smithing level required.
 * @property exp The Smithing experience.
 * @property id The item identifier.
 * @property ticks The ticks between two of them.
 * @author cbartram
 */
enum class Limbs(val bar: Int,
                 val level: Int,
                 val exp: Double,
                 val id: Int,
                 val ticks: Int = 5) {
    BRONZE(bar = BarType.BRONZE.id, level = 6, exp = 12.5, id = 8085),
    BLURITE(bar = Blurite.BAR, level = 13, exp = 17.5, id = 8087, ticks = 3),
    IRON(bar = BarType.IRON.id, level = 23, exp = 25.0, id = 8088),
    STEEL(bar = BarType.STEEL.id, level = 36, exp = 37.5, id = 8090),
    MITHRIL(bar = BarType.MITHRIL.id, level = 56, exp = 50.0, id = 8092),
    ADAMANT(bar = BarType.ADAMANT.id, level = 76, exp = 62.5, id = 8094),
    RUNE(bar = BarType.RUNE.id, level = 91, exp = 75.0, id = 8096);

    companion object {

        /**
         * The limbs by the identifier of the bar that they are made of.
         */
        val BY_BAR: Map<Int, Limbs> = entries.associateBy { it.bar }
    }
}
