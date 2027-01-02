package api.drops

import game.content.treasureTrails.EasyClues
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.def.NpcDefinition

/**
 * The drop tables of all NPCs, with the unique drops of each and how often they come. Immutable, so any thread may read it.
 *
 * An item is unique when only NPCs of one name have it in a table of their own. Bank notes, the scrolls of Treasure Trails
 * and what is on a [SharedDropTable] are not. A list that somebody chose for an NPC takes the place of that rule.
 *
 * @property normal The tables as they were made, by the ids of their NPCs.
 * @property multipliers How many times as often the unique drops come.
 * @param chosen The unique drops that somebody chose, by the ids of their NPCs. They are not those of bank notes.
 * @property fighters The tables for the players who share a kill without owning its loot, as they were made, by the ids of
 * the NPCs that have one.
 * @property chests The tables of the chests that a key opens after a kill, as they were made, by the ids of the NPCs that
 * have one.
 * @param names Finds the name of an NPC by its id, or nothing if there is no such NPC.
 * @author cbartram
 */
class NpcDropTables(val normal: Map<Int, MergedDropTable>,
                    val multipliers: DropMultipliers = DropMultipliers(),
                    private val chosen: Map<Int, Set<Int>> = emptyMap(),
                    val fighters: Map<Int, MergedDropTable> = emptyMap(),
                    val chests: Map<Int, MergedDropTable> = emptyMap(),
                    private val names: (Int) -> String? = {
                        NpcDefinition.ALL.get(it).map(NpcDefinition::getName).orElse(null)
                    }) {

    /**
     * The unique drops of every NPC with a table, by the ids that they have in it. A chosen item can be a bank note there.
     */
    val uniques: Map<Int, Set<Int>> by lazy(::findUniques)

    /**
     * The tables that the server rolls on, by the ids of their NPCs. Where nothing comes more or less often than normal,
     * it is the table of [normal] itself.
     */
    val current: Map<Int, MergedDropTable> = normal.mapValues { (npc, table) -> boosted(npc, table) }

    /**
     * The tables of [fighters] that the server rolls on, with the same unique drops and multipliers as [current].
     */
    val currentForFighters: Map<Int, MergedDropTable> = fighters.mapValues { (npc, table) -> boosted(npc, table) }

    /**
     * The tables of [chests] that the server rolls on, with the same multipliers as [current].
     */
    val currentInChests: Map<Int, MergedDropTable> = chests.mapValues { (npc, table) -> boosted(npc, table) }

    /**
     * How many times as often [npc] is set to give its unique drops. Those that nearly always drop can come less often than
     * that, because no roll gives more than one item.
     */
    fun multiplierOf(npc: Int): Double = multipliers.of(nameOf(npc))

    /**
     * Whether somebody chose the unique drops of [npc].
     */
    fun isChosen(npc: Int): Boolean = npc in chosen

    fun nameOf(npc: Int): String = names(npc) ?: "NPC $npc"

    /**
     * The unique drops of all NPCs called [name] in any case.
     */
    fun uniquesOf(name: String): Set<Int> =
        uniques.filterKeys { nameOf(it).equals(name.trim(), ignoreCase = true) }.values.flatten().toSet()

    private fun boosted(npc: Int, table: MergedDropTable): MergedDropTable {
        val multiplier = multiplierOf(npc)
        return if (multiplier == 1.0) table else table.boosted(DropBoost(uniques[npc].orEmpty(), multiplier))
    }

    private fun findUniques(): Map<Int, Set<Int>> {
        val own = normal.mapValues { (npc, table) ->
            (table.tableList + chests[npc]?.tableList.orEmpty()).filter { it !is SharedDropTable && it.chance > 0.0 }.flatMap { it.computePossibleItems() }
                .filter { !it.isNothing() && it.chance > 0.0 }.map { it.id }.toSet()
        }
        val droppedBy = HashMap<Int, MutableSet<String>>()
        for ((npc, items) in own) {
            items.forEach { droppedBy.getOrPut(unnoted(it)) { HashSet() } += nameOf(npc).lowercase() }
        }
        val common = normal.values.flatMap { it.tableList }.filterIsInstance<SharedDropTable>().distinctBy { it.name }
            .flatMap { it.computeLists() }.flatMap { (_, items) -> items }.filterNot { it.isNothing() }
            .map { unnoted(it.id) }.toSet()
        return own.mapValues { (npc, items) ->
            val listed = chosen[npc]
            items.filter {
                if (listed != null) unnoted(it) in listed
                // What comes as bank notes is a supply that players get elsewhere as well.
                else droppedBy[it]?.size == 1 && it !in common && it !in EasyClues.trailItems
            }.toSet()
        }
    }

    private fun unnoted(item: Int): Int = ItemDefinition.ALL.get(item).map { it.unnotedId.orElse(item) }.orElse(item)
}
