package api.drops

import api.drops.dsl.DropTableItemChanceReceiver
import api.drops.dsl.DropTableItemReceiver
import api.drops.dsl.MergedDropTableReceiver
import api.drops.dsl.SpecializedTableReceiver
import api.predef.*
import com.google.common.base.Preconditions.checkState
import com.google.common.collect.ArrayListMultimap
import com.google.common.collect.Multimap
import io.luna.game.model.mob.Npc
import io.luna.util.Rational
import kotlin.reflect.KClass

/**
 * A type alias for lists of [DropTableItem] types.
 */
typealias DropTableItemList = List<DropTableItem>

/**
 * Central manager for all drop table-related operations. Provides DSL-based creation, registration, and evaluation
 * of drop tables.
 *
 * Features include:
 * - NPC-specific and type-based drop table registration
 * - Combined drop tables using [MergedDropTable]
 * - Builder DSLs for constructing item lists and specialized drop tables
 *
 * @author lare96
 */
object DropTableHandler {

    /**
     * Map of NPC IDs to their assigned [MergedDropTable] instances.
     */
    private val npcIdMap = hashMapOf<Int, MergedDropTable>()

    /**
     * The tables of [getFighterTable] by the ids of their NPCs.
     */
    private val npcFighterMap = hashMapOf<Int, MergedDropTable>()

    /**
     * The tables of [getChestTable] by the ids of their NPCs.
     */
    private val npcChestMap = hashMapOf<Int, MergedDropTable>()

    /**
     * The tables that [addToNpc] puts behind those of [npcIdMap], by the ids of their NPCs.
     */
    private val npcAdditions = ArrayListMultimap.create<Int, DropTable>()

    /**
     * Map of NPC types (classes) to their assigned [MergedDropTable] instances.
     */
    private val npcTypeMap = hashMapOf<Class<out Npc>, MergedDropTable>()

    /**
     * What [getNpcDropTables] returns, or `null` after something in it changed.
     */
    private var npcTables: NpcDropTables? = null

    /**
     * How many times as often NPCs give their unique drops. A change counts from the next kill on. It does not reach the
     * tables that belong to a class of NPCs. Game thread only.
     */
    var multipliers = DropMultipliers()
        set(value) {
            field = value
            npcTables = null
        }

    /**
     * The unique drops that somebody chose for some NPCs, by the ids of those NPCs. Game thread only.
     */
    var chosenUniques: Map<Int, Set<Int>> = emptyMap()
        set(value) {
            field = value
            npcTables = null
        }

    /**
     * @return The drop table that a kill of [npc] rolls on.
     */
    fun getDropTable(npc: Npc): MergedDropTable? = npcTypeMap[npc.javaClass] ?: getDropTable(npc.id)

    /**
     * @return The drop table that a kill of [npc] rolls on.
     */
    fun getDropTable(npc: Int): MergedDropTable? = getNpcDropTables().current[npc]

    /**
     * @return The drop table for each player who shares the kill of [npc] without owning its loot, or `null` if they get
     * nothing.
     */
    fun getFighterTable(npc: Int): MergedDropTable? = getNpcDropTables().currentForFighters[npc]

    /**
     * @return The drop table of the chest that a key opens after a kill of [npc], or `null` if there is no such chest.
     */
    fun getChestTable(npc: Int): MergedDropTable? = getNpcDropTables().currentInChests[npc]

    /**
     * Tells which NPC has which drop table, without the tables that belong to a class of NPCs. The same object is returned
     * until something in it changes. Game thread only.
     */
    fun getNpcDropTables(): NpcDropTables =
        npcTables ?: NpcDropTables(withAdditions(npcIdMap, npcAdditions), multipliers, chosenUniques, HashMap(npcFighterMap),
                                   HashMap(npcChestMap))
            .also { npcTables = it }

    /**
     * A copy of [tables] with the [additions] to each NPC behind its other tables.
     */
    internal fun withAdditions(tables: Map<Int, MergedDropTable>,
                               additions: Multimap<Int, DropTable>): Map<Int, MergedDropTable> {
        val all = HashMap(tables)
        for ((npc, added) in additions.asMap()) {
            all[npc] = MergedDropTable(all[npc]?.tableList.orEmpty() + added)
        }
        return all
    }

    /**
     * Constructs a generic drop table using a DSL-style builder.
     *
     * @param action The block defining the drop table items.
     * @return A specialized table receiver to define further table behavior.
     */
    fun create(action: DropTableItemReceiver.() -> Unit): SpecializedTableReceiver {
        val items = arrayListOf<DropTableItem>()
        val builder = DropTableItemReceiver(items, false)
        action(builder)
        return SpecializedTableReceiver(builder)
    }

    /**
     * Creates a [SimpleDropTable] using a DSL and an optional drop [chance].
     *
     * @param chance The chance for the table to be rolled. Defaults to [Rational.ALWAYS].
     * @param action The block defining the drop table items.
     * @return A simple drop table instance.
     */
    fun createSimple(chance: Double = ALWAYS, action: DropTableItemReceiver.() -> Unit): SimpleDropTable {
        return create(action).table { SimpleDropTable(table, chance) }
    }

    /**
     * Creates a [SimpleDropTable] with a single item and specified drop [chance].
     *
     * @param chance The chance for the table to be rolled.
     * @param action The block returning a single drop item.
     * @return A simple drop table with one item.
     */
    fun createSingleton(
        chance: Double = ALWAYS,
        action: DropTableItemReceiver.() -> DropTableItemChanceReceiver,
    ): SimpleDropTable {
        return createSimple { action(this).chance(chance) }
    }

    /**
     * Builds a raw [List] of [DropTableItem]s using the item DSL.
     *
     * @param action The block that defines item entries.
     * @return A list of drop table items.
     */
    fun createList(action: DropTableItemReceiver.() -> Unit): DropTableItemList {
        val items = arrayListOf<DropTableItem>()
        action(DropTableItemReceiver(items, false))
        return items
    }

    /**
     * Constructs a combined [MergedDropTable] from multiple tables using the DSL.
     *
     * @param action The block defining the merged table structure.
     * @return A merged drop table instance.
     */
    fun createMerged(action: MergedDropTableReceiver.() -> Unit): MergedDropTable {
        val tables = arrayListOf<DropTable>()
        action(MergedDropTableReceiver(tables))
        return MergedDropTable(tables)
    }

    /**
     * Registers a [MergedDropTable] for a specific NPC ID.
     *
     * @param npcId The ID of the NPC to assign the drop table to.
     * @param action The block defining the table structure.
     * @return The constructed merged drop table.
     */
    fun createNpc(npcId: Int, action: MergedDropTableReceiver.() -> Unit): MergedDropTable {
        val table = createMerged(action)
        checkState(npcIdMap.putIfAbsent(npcId, table) == null,
                   "NPC ID $npcId already registered to a table.")
        npcTables = null
        return table
    }

    /**
     * Gives an NPC one more roll, on [table], on top of the drop table it has or gets later.
     *
     * @param npcId The ID of the NPC.
     * @param table The table that every kill also rolls on.
     */
    fun addToNpc(npcId: Int, table: DropTable) {
        npcAdditions.put(npcId, table)
        npcTables = null
    }

    /**
     * Registers the table that [getFighterTable] returns for a specific NPC ID.
     *
     * @param npcId The ID of the NPC to assign the drop table to.
     * @param action The block defining the table structure.
     * @return The constructed merged drop table.
     */
    fun createNpcFighters(npcId: Int, action: MergedDropTableReceiver.() -> Unit): MergedDropTable {
        val table = createMerged(action)
        checkState(npcFighterMap.putIfAbsent(npcId, table) == null,
                   "NPC ID $npcId already registered to a table for its fighters.")
        npcTables = null
        return table
    }

    /**
     * Registers the table that [getChestTable] returns for a specific NPC ID.
     *
     * @param npcId The ID of the NPC whose chest has the drop table.
     * @param action The block defining the table structure.
     * @return The constructed merged drop table.
     */
    fun createNpcChest(npcId: Int, action: MergedDropTableReceiver.() -> Unit): MergedDropTable {
        val table = createMerged(action)
        checkState(npcChestMap.putIfAbsent(npcId, table) == null,
                   "NPC ID $npcId already registered to a table for its chest.")
        npcTables = null
        return table
    }

    /**
     * Registers a [MergedDropTable] for a specific NPC type/class.
     *
     * @param npcType The Kotlin class of the NPC type to assign the drop table to.
     * @param action The block defining the table structure.
     * @return The constructed merged drop table.
     */
    fun createNpc(npcType: KClass<out Npc>, action: MergedDropTableReceiver.() -> Unit): MergedDropTable {
        val table = createMerged(action)
        checkState(npcTypeMap.putIfAbsent(npcType.java, table) == null,
                   "Class ${npcType.java} already registered to a table.")
        return table
    }
}