package api.bot.combat

import api.drops.DropTable
import api.drops.DropTableHandler
import api.drops.DropTableItem
import api.drops.MergedDropTable
import api.drops.SharedDropTable
import io.luna.game.model.def.ItemDefinition
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min
import kotlin.math.pow

/**
 * What one kill of a monster gives on average, worked out from the drop table the server rolls, with the drops that
 * come always and the gem, rare and mega rare tables. Notes count as their items. It says nothing about what an item
 * is worth: the caller gives the prices, so that each can value loot its own way.
 *
 * @author cbartram
 */
object KillValue {

    private const val COINS = 995

    /** The chance of seeing a drop at least once from which [likely] counts it. */
    private const val LIKELY = 0.5

    /** The amounts of each NPC, with the table they were worked out from, which changes when the drops are reloaded. */
    private val amountsByNpc = ConcurrentHashMap<Int, Pair<MergedDropTable, Map<Int, Double>>>()

    /** What one sub-table gives of one item: the average number and the chance of at least one, both for one roll. */
    private class Drop(val item: Int, val amount: Double, val chance: Double)

    /** The drops of each NPC, with the table they were worked out from. */
    private val dropsByNpc = ConcurrentHashMap<Int, Pair<MergedDropTable, List<Drop>>>()

    /**
     * @return The average number of each item that one kill of the NPC [npc] gives, empty if it drops nothing.
     */
    fun amounts(npc: Int): Map<Int, Double> {
        val table = DropTableHandler.getDropTable(npc) ?: return emptyMap()
        amountsByNpc[npc]?.takeIf { it.first === table }?.let { return it.second }
        return amounts(table).also { amountsByNpc[npc] = table to it }
    }

    /**
     * @return The average number of each item that one roll of [table] gives.
     */
    fun amounts(table: MergedDropTable): Map<Int, Double> {
        return total(drops(table))
    }

    /**
     * The amounts of [amounts] without the drops that [kills] kills of the NPC are unlikely to see, so that a short
     * visit doesn't count on luck. A drop is what one sub-table gives of one item, and it counts when at least one of
     * it comes more often than not. Coins of a rare table are a drop apart from the coins of the monster.
     */
    fun likely(npc: Int, kills: Double): Map<Int, Double> {
        val table = DropTableHandler.getDropTable(npc) ?: return emptyMap()
        val drops = dropsByNpc[npc]?.takeIf { it.first === table }?.second
            ?: drops(table).also { dropsByNpc[npc] = table to it }
        return likely(drops, kills)
    }

    /**
     * @return The [likely] amounts of one roll of [table] over [kills] rolls.
     */
    fun likely(table: MergedDropTable, kills: Double): Map<Int, Double> = likely(drops(table), kills)

    private fun likely(drops: List<Drop>, kills: Double): Map<Int, Double> =
        total(drops.filter { 1.0 - (1.0 - it.chance).pow(kills) >= LIKELY })

    private fun total(drops: List<Drop>): Map<Int, Double> {
        val amounts = HashMap<Int, Double>()
        for (drop in drops) amounts.merge(drop.item, drop.amount, Double::plus)
        return amounts
    }

    private fun drops(table: MergedDropTable): List<Drop> = table.tableList.flatMap { sub ->
        outcomes(sub).groupBy { (item, _) -> unnoted(item.id) }.map { (id, outcomes) ->
            Drop(id, outcomes.sumOf { (item, chance) -> chance * (item.amount.first + item.amount.last) / 2.0 },
                if (outcomes.any { (_, chance) -> chance >= 1.0 }) 1.0
                else min(1.0, outcomes.sumOf { (_, chance) -> chance }))
        }
    }

    /**
     * @param price What one of an item is worth to the caller, by its id. It is not asked for coins.
     * @return The average value of one kill of the NPC [npc] in coins.
     */
    fun value(npc: Int, price: (Int) -> Long): Double = value(amounts(npc), price)

    /**
     * @return The value in coins of [amounts], as [amounts] returns them.
     */
    fun value(amounts: Map<Int, Double>, price: (Int) -> Long): Double =
        amounts.entries.sumOf { (id, amount) -> amount * if (id == COINS) 1L else price(id) }

    /**
     * @return The chance that one kill of the NPC [npc] gives at least one of the item [item].
     */
    fun chance(npc: Int, item: Int): Double = DropTableHandler.getDropTable(npc)?.let { chance(it, item) } ?: 0.0

    /**
     * @return The chance that one roll of [table] gives at least one of the item [item].
     */
    fun chance(table: MergedDropTable, item: Int): Double {
        var none = 1.0
        for (drop in drops(table)) if (drop.item == item) none *= 1.0 - drop.chance
        return 1.0 - none
    }

    /**
     * Every item that one sub-table can give, with the chance that it gives it. A sub-table gives all of its certain
     * items and one of the others.
     */
    private fun outcomes(table: DropTable): List<Pair<DropTableItem, Double>> {
        val tableChance = min(1.0, table.chance)
        val lists = if (table is SharedDropTable) table.computeLists()
            else listOf(1.0 to table.computeTable(null, null))
        return lists.flatMap { (picked, items) ->
            val (always, rolled) = items.partition { it.chance >= 1.0 }
            val total = maxOf(1.0, rolled.sumOf { it.chance })
            val weighted = rolled.map {
                it to if (rolled.size == 1) min(1.0, it.chance) else it.chance / total
            }
            (always.map { it to 1.0 } + weighted).filterNot { (item, _) -> item.isNothing() }
                .map { (item, chance) -> item to tableChance * picked * chance }
        }
    }

    private fun unnoted(id: Int): Int = ItemDefinition.ALL.get(id).map { it.unnotedId.orElse(id) }.orElse(id)
}
