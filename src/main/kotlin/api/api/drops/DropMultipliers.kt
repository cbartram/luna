package api.drops

import io.luna.Luna

/**
 * How many times as often NPCs give their unique drops. 1 is the normal rate, and 0 turns them off.
 *
 * @property everywhere The multiplier of every NPC without one of its own.
 * @param monsters The multipliers that single NPCs have instead, by their names in any case.
 * @author cbartram
 */
class DropMultipliers(val everywhere: Double = 1.0, monsters: Map<String, Double> = emptyMap()) {

    companion object {

        /**
         * The multipliers of `game.unique_drops` in `luna.jsonc`.
         */
        fun configured(): DropMultipliers =
            Luna.settings().game().uniqueDrops().let { DropMultipliers(it.multiplier(), it.monsters()) }

        /**
         * Writes a multiplier: `5x`, or `2.5x` where it is not a whole number.
         */
        fun format(multiplier: Double): String = "${multiplier.toBigDecimal().stripTrailingZeros().toPlainString()}x"

        private fun key(name: String) = name.trim().lowercase()
    }

    /**
     * The multipliers of single NPCs by their names in lower case.
     */
    val monsters: Map<String, Double> = monsters.mapKeys { (name, _) -> key(name) }.toSortedMap()

    init {
        require((this.monsters.values + everywhere).all { it.isFinite() && it >= 0.0 }) {
            "A multiplier has to be 0 or more."
        }
    }

    /**
     * Finds the multiplier of the NPCs called [name].
     */
    fun of(name: String): Double = ownOf(name) ?: everywhere

    /**
     * Finds the multiplier that the NPCs called [name] have instead of [everywhere], or `null` if they have none.
     */
    fun ownOf(name: String): Double? = monsters[key(name)]

    /**
     * Gives the NPCs called [name] a multiplier of their own, or none if [multiplier] is `null`.
     */
    fun with(name: String, multiplier: Double?): DropMultipliers =
        DropMultipliers(everywhere, if (multiplier == null) monsters - key(name) else monsters + (key(name) to multiplier))

    /**
     * Changes the multiplier of every NPC without one of its own.
     */
    fun withEverywhere(multiplier: Double): DropMultipliers = DropMultipliers(multiplier, monsters)
}
