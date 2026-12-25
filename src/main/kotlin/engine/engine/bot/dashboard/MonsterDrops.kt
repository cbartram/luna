package engine.bot.dashboard

import api.drops.DropTable
import api.drops.MergedDropTable
import api.drops.SharedDropTable
import api.drops.SimpleDropTable
import com.google.common.collect.ImmutableList
import com.google.common.collect.ImmutableMap
import com.google.gson.annotations.SerializedName
import engine.combat.drops.StaticNpcDropRoll
import game.content.treasureTrails.EasyClues
import game.content.treasureTrails.TrailClues
import game.content.treasureTrails.TrailTier
import game.content.treasureTrails.TreasureTrails
import game.player.command.DropRates
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.def.NpcDefinition
import io.luna.game.model.mob.combat.state.NpcCombatContext
import io.luna.util.GsonUtils
import io.luna.util.parser.impl.ImportedNpcs
import org.apache.logging.log4j.LogManager
import java.io.IOException
import java.nio.file.Path
import java.time.Instant

/**
 * Turns the drop tables that the server rolls on into what the dashboard shows. It takes them from the server and not
 * from their files, so a monster is there as soon as it has a drop table, wherever that was made. Not safe for use by
 * several threads.
 *
 * @param uniques The file with the unique drops that somebody chose.
 * @param definitionOf Finds the definition of an NPC by its id, or nothing if there is none.
 * @param isBoss Tells by its id whether an NPC is a boss.
 * @author cbartram
 */
internal class MonsterDrops(private val uniques: Path = UNIQUES,
                            private val definitionOf: (Int) -> NpcDefinition? = { NpcDefinition.ALL.get(it).orElse(null) },
                            private val isBoss: (Int) -> Boolean = NpcCombatContext::isBoss) {

    companion object {
        private val logger = LogManager.getLogger(MonsterDrops::class.java)

        val UNIQUES: Path = Path.of("data", "game", "def", "npcs", "uniques.jsonc")
    }

    /**
     * What one kind of NPC drops.
     */
    private data class Loot(val drops: List<DropSnapshot>, val shared: List<SharedRollSnapshot>)

    /**
     * The tables that [latest] was made from.
     */
    private var tables: Map<Int, MergedDropTable> = emptyMap()

    private var latest = DropsSnapshot(Instant.EPOCH, emptyMap(), emptyList(), emptyList())

    /**
     * Describes drop tables. The work is only done again after one of them was replaced.
     *
     * @param tables The drop tables by the ids of their NPCs.
     */
    fun snapshot(tables: Map<Int, MergedDropTable>, time: Instant): DropsSnapshot {
        if (tables != this.tables) {
            latest = describe(tables, time)
            this.tables = tables
        }
        return latest.copy(time = time)
    }

    private fun describe(tables: Map<Int, MergedDropTable>, time: Instant): DropsSnapshot {
        val shared = LinkedHashMap<String, SharedDropsSnapshot>()
        val loot = tables.toSortedMap().mapValues { (npc, table) -> lootOf(npc, table, shared) }
        val groups = loot.keys.groupBy { nameOf(it).lowercase() }.toSortedMap()

        val droppedBy = HashMap<Int, MutableSet<String>>()
        for ((name, npcs) in groups) {
            npcs.flatMap { loot.getValue(it).drops }.filter { it.chance > 0 }
                .forEach { droppedBy.getOrPut(unnoted(it.item)) { HashSet() } += name }
        }
        val common = shared.values.flatMap { table -> table.drops.map { unnoted(it.item) } }.toSet()
        val chosen = readUniques()

        val monsters = groups.values.map { npcs ->
            val forms = npcs.groupBy { loot.getValue(it) to chosen[it] }.map { (key, same) ->
                val (found, listed) = key
                val unique = found.drops.filter { it.chance > 0 }.map { it.item }.distinct().filter {
                    if (listed != null) unnoted(it) in listed
                    // What comes as bank notes is a supply that players get elsewhere as well.
                    else droppedBy[it]?.size == 1 && it !in common && it !in EasyClues.trailItems
                }
                MonsterFormSnapshot(ImmutableList.copyOf(same),
                    ImmutableList.copyOf(same.map(::levelOf).filter { it > 0 }.distinct().sorted()),
                    ImmutableList.copyOf(unique), listed != null, found.drops, found.shared)
            }
            MonsterDropsSnapshot(nameOf(npcs.first()), npcs.any(isBoss),
                ImmutableList.copyOf(forms.sortedBy { it.levels.firstOrNull() ?: 0 }))
        }
        val items = (loot.values.flatMap { it.drops } + shared.values.flatMap { it.drops }).map { it.item }.toSortedSet()
        return DropsSnapshot(time, ImmutableMap.copyOf(items.associateWith(::describeItem)),
            ImmutableList.copyOf(shared.values), ImmutableList.copyOf(monsters))
    }

    /**
     * @param shared The tables that many monsters have in common, by name. New ones are added.
     */
    private fun lootOf(npc: Int, table: MergedDropTable, shared: MutableMap<String, SharedDropsSnapshot>): Loot {
        val drops = ArrayList<DropSnapshot>()
        val rolls = ArrayList<SharedRollSnapshot>()
        table.tableList.forEachIndexed { roll, part ->
            if (part is SharedDropTable) {
                shared.getOrPut(part.name) { SharedDropsSnapshot(part.name, dropsOf(part)) }
                rolls += SharedRollSnapshot(shared.keys.indexOf(part.name), part.chance)
            } else {
                drops += dropsOf(part, roll)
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
            DropSnapshot(scrollOf(it), 1, 1, 1.0 / TreasureTrails.SCROLL_ODDS, table.tableList.size)
        }
        return Loot(ImmutableList.copyOf(given + listOfNotNull(scroll)), ImmutableList.copyOf(rolls))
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

    private fun nameOf(npc: Int): String = definitionOf(npc)?.name ?: "NPC $npc"

    private fun levelOf(npc: Int): Int = definitionOf(npc)?.combatLevel ?: 0

    /**
     * Reads the unique drops that somebody chose, by the ids of their NPCs.
     */
    private fun readUniques(): Map<Int, Set<Int>> = try {
        GsonUtils.readAsType(uniques, Array<UniqueDrops>::class.java)
            .flatMap { entry -> entry.npcs.map { it to entry.items.toSet() } }.toMap()
    } catch (e: IOException) {
        logger.error("The unique drops of the dashboard could not be read.", e)
        emptyMap()
    }
}

/**
 * The unique drops that somebody chose for some NPCs.
 *
 * @property items The ids of the items, not those of their bank notes.
 * @author cbartram
 */
internal class UniqueDrops(private val ids: List<Int>?,
                           @SerializedName("old_school_ids") private val oldSchoolIds: List<Int>?,
                           val items: List<Int>) {

    /**
     * The numbers in the cache of these NPCs.
     */
    val npcs: List<Int>
        get() = ids.orEmpty() + oldSchoolIds.orEmpty().map { ImportedNpcs.npc(it) }
}
