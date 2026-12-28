package game.skill.fletching.cutLog

import com.google.common.collect.ImmutableList
import game.skill.fletching.attachArrow.Arrow
import game.skill.fletching.stringBow.Bow
import game.skill.fletching.stringBow.Bow.*

/**
 * An enum representing a log that can be cut into arrow shafts or an unstrung [Bow].
 *
 * @property id The log item.
 * @property bows The recipes bots choose from, which saved bot sessions and recipes address by position. Only normal
 * logs carry arrow shafts here, so bots never cut a better log into shafts.
 * @property shaftLevel The Fletching level needed to cut arrow shafts from this log.
 * @property shaftSets How many sets of [Arrow.SET_AMOUNT] arrow shafts one log gives.
 * @author lare96
 */
enum class Log(val id: Int,
               val bows: List<Bow>,
               val shaftLevel: Int,
               val shaftSets: Int,
               private val bowLabels: List<String>) {
    NORMAL(id = 1511,
           bows = listOf(ARROW_SHAFT, SHORTBOW, LONGBOW),
           shaftLevel = 1,
           shaftSets = 1,
           bowLabels = listOf("Short Bow", "Long Bow")),
    OAK(id = 1521,
        bows = listOf(OAK_SHORTBOW, OAK_LONGBOW),
        shaftLevel = 15,
        shaftSets = 2,
        bowLabels = listOf("Oak Short Bow", "Oak Long Bow")),
    WILLOW(id = 1519,
           bows = listOf(WILLOW_SHORTBOW, WILLOW_LONGBOW),
           shaftLevel = 30,
           shaftSets = 3,
           bowLabels = listOf("Willow Short Bow", "Willow Long Bow")),
    MAPLE(id = 1517,
          bows = listOf(MAPLE_SHORTBOW, MAPLE_LONGBOW),
          shaftLevel = 45,
          shaftSets = 4,
          bowLabels = listOf("Maple Short Bow", "Maple Long Bow")),
    YEW(id = 1515,
        bows = listOf(YEW_SHORTBOW, YEW_LONGBOW),
        shaftLevel = 60,
        shaftSets = 5,
        bowLabels = listOf("Yew Short Bow", "Yew Long Bow")),
    MAGIC(id = 1513,
          bows = listOf(MAGIC_SHORTBOW, MAGIC_LONGBOW),
          shaftLevel = 75,
          shaftSets = 6,
          bowLabels = listOf("Magic Short Bow", "Magic Long Bow"));

    companion object {

        /**
         * The knife identifier.
         */
        const val KNIFE = 946

        /**
         * An immutable copy of [values].
         */
        val VALUES = ImmutableList.copyOf(values())
    }

    /**
     * The number of arrow shafts one log gives.
     */
    val shaftAmount = shaftSets * Arrow.SET_AMOUNT

    /**
     * The recipes of the make dialogue in the order it shows them, arrow shafts first.
     */
    val menu: List<Bow> = listOf(ARROW_SHAFT) + (bows - ARROW_SHAFT)

    /**
     * The text under each item of [menu].
     */
    val labels: Array<String> = (listOf("$shaftAmount Arrow Shafts") + bowLabels).toTypedArray()

    /**
     * An array of the item identifiers of [menu].
     */
    val unstrungIds = menu.map { it.unstrung }.toIntArray()

    /**
     * The Fletching level needed to cut [bow] from this log.
     */
    fun level(bow: Bow): Int = if (bow == ARROW_SHAFT) shaftLevel else bow.level

    /**
     * The experience for cutting [bow] from this log.
     */
    fun exp(bow: Bow): Double = if (bow == ARROW_SHAFT) shaftSets * bow.exp else bow.exp
}