package api.drops

import api.predef.*

/**
 * A drop table that many monsters have in common. A roll on it first picks one of several item lists, and then an item
 * of that list.
 *
 * @property name What players call the table.
 * @param chance The chance to roll on this table.
 * @author cbartram
 */
abstract class SharedDropTable(val name: String, chance: Double = ALWAYS) : DropTable(chance) {

    /**
     * The item lists that a roll picks from for a player without a Ring of Wealth, each after the chance that it is
     * picked. The chances add up to 1.
     */
    abstract fun computeLists(): List<Pair<Double, DropTableItemList>>

    /**
     * Stays as it is, because it belongs to no monster in particular.
     */
    override fun boosted(boost: DropBoost): DropTable = this
}
