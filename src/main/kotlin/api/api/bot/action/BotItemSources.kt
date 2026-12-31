package api.bot.action

import api.drops.DropTable
import api.drops.DropTableHandler
import api.drops.NpcDropTables
import engine.bot.coordinator.skill.ProductionCatalogue
import io.luna.game.model.World
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.item.GroundItem
import io.luna.game.model.item.shop.Shop
import io.luna.game.model.mob.Npc

/**
 * Says if an item has a source that repeats.
 *
 * Gathering, thieving, chests, clues, minigames and much of production give items out in code alone, so an item counts
 * as having a source unless it is in [REVIEWED]. An item of that list has one all the same when a monster drops it, a
 * shop restocks it, it spawns on the ground, another form of it has a source or a recipe of bots makes it.
 *
 * The answer is worked out from the drop tables, shops and spawns that are loaded, and again at the first question
 * after the drop tables have changed. Until drop tables and the spawns have loaded, every item has a source.
 *
 * @author cbartram
 */
object BotItemSources {

    /** One way to make [outputs], which needs all of [inputs]. */
    data class Recipe(val inputs: Set<Int>, val outputs: Set<Int>)

    /**
     * The tradeable items that no code gives out, apart from what the data and the tables say.
     */
    internal val REVIEWED: Set<Int> = setOf(
        1478, // Amulet of accuracy, which only the Imp Catcher quest gives.
        981, // Disk of returning.
        6750, 6752, // Black desert clothes.
        6760, 6762, 6764, // The god mjolnirs.
        6215, 6235, 6237, 6257, 6259, 6279, // Broodoo shields.
        6335, 6337, 6339, // Tribal masks.
        6319, // Proboscis.
        7668, // Gadderhammer.
        7759, 7761, 7763, 7765, 7767, 7769, 7771, // Toys.
        // White knight equipment.
        6587, 6589, 6591, 6593, 6595, 6597, 6599, 6601, 6605, 6607, 6609, 6611, 6613, 6615, 6617, 6619, 6621, 6623,
        6625, 6627, 6629, 6631, 6633
    )

    private val dose = Regex("\\s*\\(\\d+\\)$")
    private val poison = Regex("\\s*\\((p?\\+{1,2}|p|kp|s)\\)$")

    @Volatile
    private var npcs: List<Pair<Int, String>>? = null

    @Volatile
    private var ground: Set<Int>? = null

    /** The drop tables that [missing] was worked out from. */
    @Volatile
    private var answeredFrom: NpcDropTables? = null

    @Volatile
    private var missing: Set<Int> = emptySet()

    /** The answer that a test gives in place of the computed one. */
    private var assumed: Set<Int>? = null

    /** Where the drop tables come from, which is another instance after any table is registered. */
    internal var dropTables: () -> NpcDropTables = DropTableHandler::getNpcDropTables

    /** Takes the NPCs that spawn in the world. */
    fun installNpcSpawns(spawns: Collection<Npc>) {
        npcs = spawns.map { it.id to it.def().name }
        answeredFrom = null
    }

    /** Takes the items that lie on the ground of the world. */
    fun installGroundSpawns(spawns: Collection<GroundItem>) {
        ground = spawns.mapTo(HashSet()) { it.id }
        answeredFrom = null
    }

    /** Takes the items without a source as they are, for tests. */
    internal fun use(without: Set<Int>) {
        assumed = without
    }

    /** Forgets all that was installed, so that every item has a source again. */
    internal fun reset() {
        npcs = null
        ground = null
        answeredFrom = null
        assumed = null
        dropTables = DropTableHandler::getNpcDropTables
    }

    /** If an item, or its bank note, has a source that repeats. */
    fun exists(world: World, itemId: Int): Boolean {
        val none = assumed ?: find(world) ?: return true
        return unnoted(itemId) !in none
    }

    private fun find(world: World): Set<Int>? {
        val spawned = npcs ?: return null
        val lying = ground ?: return null
        val tables = dropTables()
        if (tables === answeredFrom) return missing
        if (tables.normal.isEmpty()) return null
        val drops = (tables.normal.entries + tables.fighters.entries).map { it.key to it.value }
        val recipes = ProductionCatalogue.entries.map { Recipe(it.inputs, it.outputs) }
        return withoutSource(REVIEWED, drops, spawned, tables::nameOf, lying, world.shops.values(), recipes).also {
            missing = it
            answeredFrom = tables
        }
    }

    /**
     * The [items] that no source gives. A monster counts when it spawns, or another of its name does.
     */
    internal fun withoutSource(items: Set<Int>, drops: Collection<Pair<Int, DropTable>>,
                               spawned: Collection<Pair<Int, String>>, nameOf: (Int) -> String, ground: Set<Int>,
                               shops: Collection<Shop>, recipes: Collection<Recipe>): Set<Int> {
        val spawnedIds = spawned.mapTo(HashSet()) { it.first }
        val spawnedNames = spawned.mapTo(HashSet()) { it.second.lowercase() }
        val found = HashSet<Int>()
        for ((npc, table) in drops) {
            if (npc !in spawnedIds && nameOf(npc).lowercase() !in spawnedNames) continue
            table.computePossibleItems().filter { !it.isNothing() && it.chance > 0.0 }
                .forEach { found += unnoted(it.id) }
        }
        ground.forEach { found += unnoted(it) }
        for (shop in shops) {
            if (shop.restockPolicy == null) continue
            for ((index, item) in shop.items.withIndex()) {
                // A slot that is full at no stock never fills up.
                if (item != null && shop.originalStock(index) > 0) found += unnoted(item.id)
            }
        }
        val none = items.filterTo(HashSet()) { it !in found }
        val forms = forms(items + found)
        var size = -1
        while (size != none.size) {
            size = none.size
            for ((from, to) in forms) {
                if (from.any { it !in none }) none.removeAll(to)
            }
            for (recipe in recipes) {
                if (recipe.inputs.all { unnoted(it) !in none }) recipe.outputs.forEach { none.remove(unnoted(it)) }
            }
        }
        return none
    }

    /**
     * Which forms of an item give which: the doses and charges of a thing give each other, and a plain weapon gives its
     * poisoned forms.
     */
    private fun forms(items: Collection<Int>): List<Pair<List<Int>, List<Int>>> {
        val names = items.toHashSet().mapNotNull { id ->
            ItemDefinition.ALL.get(id).map { id to it.name.lowercase() }.orElse(null)
        }
        val result = ArrayList<Pair<List<Int>, List<Int>>>()
        names.groupBy({ dose.replace(it.second, "") }, { it.first }).values.filter { it.size > 1 }
            .forEach { result += it to it }
        val plain = names.groupBy({ it.second }, { it.first })
        for ((id, name) in names) {
            val base = poison.replace(name, "")
            if (base != name) plain[base]?.let { result += it to listOf(id) }
        }
        return result
    }

    private fun unnoted(id: Int): Int = ItemDefinition.ALL.get(id).map { it.unnotedId.orElse(id) }.orElse(id)
}
