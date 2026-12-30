package game.skill.fletching.crossbow

import game.skill.smithing.limbs.Limbs

/**
 * The crossbows that players make. A knife cuts the stock from a log, a hammer joins it with the [limbs], and a string
 * finishes the crossbow. All three steps need the same Fletching level.
 *
 * @property level The Fletching level required.
 * @property log The log that the stock is cut from.
 * @property stock The stock identifier.
 * @property limbs The limbs.
 * @property unstrung The identifier of the crossbow without a string.
 * @property strung The identifier of the finished crossbow.
 * @property stockExp The experience for cutting the stock.
 * @property joinExp The experience for joining the stock and the limbs.
 * @property stringExp The experience for adding the string.
 * @property joinAnimation The Old School number of the animation for joining.
 * @property stringAnimation The Old School number of the animation for adding the string.
 * @author cbartram
 */
enum class Crossbow(val level: Int,
                    val log: Int,
                    val stock: Int,
                    val limbs: Limbs,
                    val unstrung: Int,
                    val strung: Int,
                    val stockExp: Double,
                    val joinExp: Double,
                    val stringExp: Double,
                    val joinAnimation: Int,
                    val stringAnimation: Int) {
    BRONZE(level = 9, log = 1511, stock = 8071, limbs = Limbs.BRONZE, unstrung = 8098, strung = 8060,
           stockExp = 6.0, joinExp = 12.0, stringExp = 6.0, joinAnimation = 4436, stringAnimation = 6671),
    BLURITE(level = 24, log = 1521, stock = 8073, limbs = Limbs.BLURITE, unstrung = 8100, strung = 8062,
            stockExp = 16.0, joinExp = 32.0, stringExp = 16.0, joinAnimation = 4437, stringAnimation = 6672),
    IRON(level = 39, log = 1519, stock = 8075, limbs = Limbs.IRON, unstrung = 8101, strung = 8063,
         stockExp = 22.0, joinExp = 44.0, stringExp = 22.0, joinAnimation = 4438, stringAnimation = 6673),
    STEEL(level = 46, log = 6333, stock = 8077, limbs = Limbs.STEEL, unstrung = 8103, strung = 8065,
          stockExp = 27.0, joinExp = 54.0, stringExp = 27.0, joinAnimation = 4439, stringAnimation = 6674),
    MITHRIL(level = 54, log = 1517, stock = 8079, limbs = Limbs.MITHRIL, unstrung = 8105, strung = 8067,
            stockExp = 32.0, joinExp = 64.0, stringExp = 32.0, joinAnimation = 4440, stringAnimation = 6675),
    ADAMANT(level = 61, log = 6332, stock = 8081, limbs = Limbs.ADAMANT, unstrung = 8107, strung = 8069,
            stockExp = 41.0, joinExp = 82.0, stringExp = 41.0, joinAnimation = 4441, stringAnimation = 6676),
    RUNE(level = 69, log = 1515, stock = 8083, limbs = Limbs.RUNE, unstrung = 8109, strung = 8024,
         stockExp = 50.0, joinExp = 100.0, stringExp = 50.0, joinAnimation = 4442, stringAnimation = 6677);

    companion object {

        /**
         * The crossbow string identifier.
         */
        const val STRING = 8111

        /**
         * The crossbows by the log that their stock is cut from.
         */
        val BY_LOG: Map<Int, Crossbow> = entries.associateBy { it.log }
    }
}
