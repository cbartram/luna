package api.drops

/**
 * Makes some items of a drop table come [multiplier] times as often.
 *
 * A roll still gives one item at most. The room for the boosted items comes from the part of the roll that gives nothing,
 * and once that is used up, every other item of the roll gives up the same share of its chance. Boosted items that would
 * come in more than every roll fill all of it and keep their proportions. What always drops stays as it is.
 *
 * @param items The ids of the items, as they are in the table.
 * @param multiplier The factor. Below 1 the items come less often, and what they lose gives nothing.
 * @author cbartram
 */
class DropBoost(private val items: Set<Int>, private val multiplier: Double) {

    /**
     * Whether [table] has an item that this changes the chance of.
     */
    fun changes(table: DropTableItemList): Boolean =
        multiplier != 1.0 && table.any { it.id in items && it.chance > 0.0 && it.chance < 1.0 }

    /**
     * Works out the new chances of the items of one roll. All items stay in their order, but the entries that stand for
     * nothing are left out, because a roll gives nothing for whatever part of it no item has.
     */
    fun apply(table: DropTableItemList): DropTableItemList {
        if (!changes(table)) {
            return table
        }
        val rolled = table.filter { it.chance < 1.0 }
        // Chances that add up to more than 1 are weights.
        val total = maxOf(1.0, rolled.sumOf { it.chance })
        val wanted = rolled.filter { it.id in items }.sumOf { it.chance } / total * multiplier
        val boosted = multiplier / total / maxOf(1.0, wanted)
        val left = 1.0 - minOf(1.0, wanted)
        val others = rolled.filterNot { it.id in items || it.isNothing() }.sumOf { it.chance } / total
        val rest = if (others > left) left / others / total else 1.0 / total
        return table.filterNot { it.isNothing() }.map {
            when {
                it.chance >= 1.0 -> it
                it.id in items -> DropTableItem(it.id, it.amount, it.chance * boosted)
                else -> DropTableItem(it.id, it.amount, it.chance * rest)
            }
        }
    }
}
