package engine.bot.dashboard

import api.drops.DropTable
import api.drops.MergedDropTable
import api.drops.NpcDropTables
import api.drops.SharedDropTable
import api.drops.SimpleDropTable
import com.google.common.collect.ImmutableList
import com.google.common.collect.ImmutableMap
import engine.combat.drops.StaticNpcDropRoll
import game.content.treasureTrails.EasyClues
import game.content.treasureTrails.TrailClues
import game.content.treasureTrails.TrailTier
import game.content.treasureTrails.TreasureTrails
import game.player.command.DropRates
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.def.NpcDefinition
import io.luna.game.model.mob.combat.state.NpcCombatContext
import java.time.Instant
import kotlin.math.abs

/**
 * Turns the drop tables that the server rolls on into what the dashboard shows. It takes them from the server and not
 * from their files, so a monster is there as soon as it has a drop table, wherever that was made. Not safe for use by
 * several threads.
 *
 * @param definitionOf Finds the definition of an NPC by its id, or nothing if there is none.
 * @param isBoss Tells by its id whether an NPC is a boss.
 * @author cbartram
 */
internal class MonsterDrops(private val definitionOf: (Int) -> NpcDefinition? = { NpcDefinition.ALL.get(it).orElse(null) },
                            private val isBoss: (Int) -> Boolean = NpcCombatContext::isBoss) {

    companion object {

        /**
         * Chances that are closer than this only differ by how they were worked out.
         */
        private const val SAME = 1e-12
    }

    /**
     * What one kind of NPC drops.
     *
     * @property uniques The ids of its unique drops.
     * @property chosen Whether somebody chose those.
     * @property multiplier How many times as often it is set to give them.
     * @property fighters What the other players in the fight get.
     * @property chest What the chest gives that a key opens after a kill.
     */
    private data class Loot(val drops: List<DropSnapshot>, val shared: List<SharedRollSnapshot>, val uniques: Set<Int>,
                            val chosen: Boolean, val multiplier: Double, val fighters: List<DropSnapshot>,
                            val chest: List<DropSnapshot>)

    /**
     * The tables that [latest] was made from.
     */
    private var tables: NpcDropTables? = null

    private var latest = DropsSnapshot(Instant.EPOCH, 1.0, emptyMap(), emptyList(), emptyList())

    /**
     * Describes drop tables. The work is only done again for other [tables], which the server makes after any change.
     */
    fun snapshot(tables: NpcDropTables, time: Instant): DropsSnapshot {
        if (tables !== this.tables) {
            latest = describe(tables, time)
            this.tables = tables
        }
        return latest.copy(time = time)
    }

    private fun describe(tables: NpcDropTables, time: Instant): DropsSnapshot {
        val shared = LinkedHashMap<String, SharedDropsSnapshot>()
        val loot = tables.normal.keys.toSortedSet().associateWith { lootOf(it, tables, shared) }
        val groups = loot.keys.groupBy { tables.nameOf(it).lowercase() }.toSortedMap()
        val monsters = groups.values.map { npcs ->
            val forms = npcs.groupBy(loot::getValue).map { (found, same) ->
                MonsterFormSnapshot(ImmutableList.copyOf(same),
                    ImmutableList.copyOf(same.map(::levelOf).filter { it > 0 }.distinct().sorted()),
                    ImmutableList.copyOf((found.drops + found.chest).map { it.item }.distinct().filter { it in found.uniques }),
                    found.chosen, found.multiplier, found.drops, found.shared, found.fighters, found.chest)
            }
            MonsterDropsSnapshot(tables.nameOf(npcs.first()), npcs.any(isBoss),
                ImmutableList.copyOf(forms.sortedBy { it.levels.firstOrNull() ?: 0 }))
        }
        val items = (loot.values.flatMap { it.drops + it.fighters + it.chest } + shared.values.flatMap { it.drops })
            .map { it.item }.toSortedSet()
        return DropsSnapshot(time, tables.multipliers.everywhere, ImmutableMap.copyOf(items.associateWith(::describeItem)),
            ImmutableList.copyOf(shared.values), ImmutableList.copyOf(monsters))
    }

    /**
     * @param shared The tables that many monsters have in common, by name. New ones are added.
     */
    private fun lootOf(npc: Int, tables: NpcDropTables, shared: MutableMap<String, SharedDropsSnapshot>): Loot {
        val normal = tables.normal.getValue(npc).tableList
        val drops = ArrayList<DropSnapshot>()
        val rolls = ArrayList<SharedRollSnapshot>()
        tables.current.getValue(npc).tableList.forEachIndexed { roll, part ->
            if (part is SharedDropTable) {
                shared.getOrPut(part.name) { SharedDropsSnapshot(part.name, dropsOf(part)) }
                rolls += SharedRollSnapshot(shared.keys.indexOf(part.name), part.chance)
            } else {
                drops += dropsOf(part, normal[roll], roll)
            }
        }
        val tier = TrailClues.tierForNpc(npc)
        // As a kill does, see TreasureTrails.nativeDrop and TreasureTrails.drop.
        val given = drops.mapNotNull { drop ->
            val scroll = TrailClues.byId[drop.item]
            when {
                drop.item !in EasyClues.trailItems -> drop
                tier != null || scroll == null -> null
                else -> drop.copy(item = scrollOf(scroll.tier))
            }
        }
        val scroll = tier?.let {
            DropSnapshot(scrollOf(it), 1, 1, 1.0 / TreasureTrails.SCROLL_ODDS, normal.size)
        }
        return Loot(ImmutableList.copyOf(given + listOfNotNull(scroll)), ImmutableList.copyOf(rolls),
            tables.uniques.getValue(npc), tables.isChosen(npc), tables.multiplierOf(npc),
            lootOf(tables.fighters[npc], tables.currentForFighters[npc]),
            lootOf(tables.chests[npc], tables.currentInChests[npc]))
    }

    /**
     * What a table gives [now] that is not the one of the kill itself, with the chances of the [normal] one where those are
     * others. It is empty without such a table.
     */
    private fun lootOf(normal: MergedDropTable?, now: MergedDropTable?): List<DropSnapshot> {
        if (normal == null || now == null) return ImmutableList.of()
        return ImmutableList.copyOf(now.tableList.flatMapIndexed { roll, part ->
            dropsOf(part, normal.tableList[roll], roll)
        })
    }

    /**
     * What a table gives now that only belongs to some monsters, with the [normal] chances where those are others.
     */
    private fun dropsOf(table: DropTable, normal: DropTable, roll: Int): List<DropSnapshot> {
        val drops = dropsOf(table, roll)
        if (table === normal) {
            return drops
        }
        // Tables with other chances keep their items in the same order.
        return drops.zip(dropsOf(normal, roll)) { now, before ->
            if (abs(now.chance - before.chance) < SAME) now else now.copy(normal = before.chance)
        }
    }

    /**
     * What a table gives that only belongs to some monsters.
     */
    private fun dropsOf(table: DropTable, roll: Int): List<DropSnapshot> = when (table) {
        is SimpleDropTable, is StaticNpcDropRoll -> DropRates.of(table).map { drop(it.id, it.amount, it.chance, roll) }
        // Tables that roll in their own way list the chance of each item in the end.
        else -> table.computePossibleItems().filterNot { it.isNothing() }
            .map { drop(it.id, it.amount, it.chance * table.chance, roll) }
    }

    /**
     * What one roll on a table gives that many monsters have in common. An item in several of its lists is there once.
     */
    private fun dropsOf(table: SharedDropTable): List<DropSnapshot> = ImmutableList.copyOf(
        table.computeLists().flatMap { (picked, items) -> DropRates.of(SimpleDropTable(items, picked)) }
            .groupBy { it.id to it.amount }
            .map { (item, rates) -> drop(item.first, item.second, rates.sumOf { it.chance }, 0) })

    private fun drop(item: Int, amount: IntRange, chance: Double, roll: Int) =
        DropSnapshot(item, amount.first, amount.last, chance, roll)

    private fun describeItem(item: Int): DropItemSnapshot {
        val definition = ItemDefinition.ALL.get(item).orElse(null) ?: return DropItemSnapshot("Item $item", null)
        val tier = TrailClues.byId[item]?.tier
        return DropItemSnapshot(definition.name + if (tier == null) "" else " (${tier.name.lowercase()})",
            unnoted(item).takeIf { it != item })
    }

    /**
     * The scroll that stands for every scroll of a tier, because a kill gives any of them.
     */
    private fun scrollOf(tier: TrailTier): Int = TrailClues.all.first { it.tier == tier }.id

    private fun unnoted(item: Int): Int = ItemDefinition.ALL.get(item).map { it.unnotedId.orElse(item) }.orElse(item)

    private fun levelOf(npc: Int): Int = definitionOf(npc)?.combatLevel ?: 0
}
