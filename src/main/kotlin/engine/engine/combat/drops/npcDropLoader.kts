package engine.combat.drops

import api.drops.DropMultipliers
import api.drops.DropTableHandler
import api.drops.GenericDropTables
import api.drops.dsl.MergedDropTableReceiver
import api.predef.*
import api.predef.ext.*
import com.google.common.collect.ArrayListMultimap
import com.google.common.collect.ListMultimap
import io.luna.game.event.impl.ServerStateChangedEvent.ServerLaunchEvent
import io.luna.game.model.def.ItemDefinition
import io.luna.util.GsonUtils
import io.luna.util.parser.AreaFiles
import java.nio.file.Paths
import java.util.concurrent.CompletableFuture

/**
 * Loads all parsed NPC drop definitions into the drop-table DSL.
 *
 * Each [StaticNpcDropTable] is first grouped by its sub-table identifier so that every unique logical table can be
 * emitted as its own DSL `table { ... }` block.
 *
 * @param loadedDrops The parsed NPC drop definitions read from JSON.
 */
fun load(loadedDrops: Array<StaticNpcDropTable>) {
    for (table in loadedDrops) {
        loadTable(table, subTablesOf(table.drops))
        table.fighterDrops?.let { drops ->
            val subTables = subTablesOf(drops)
            for (id in table.ids) {
                DropTableHandler.createNpcFighters(id) { addSubTables(subTables) }
            }
        }
        loadChest(table)
    }
    logger.debug("Loaded {} NPC drop tables!", loadedDrops.size)
    engine.bot.coordinator.EquipmentDropSources.installTables(loadedDrops)
}

/**
 * Registers what the chest gives that belongs to the NPCs of [table], if they have one.
 */
fun loadChest(table: StaticNpcDropTable) {
    val subTables = subTablesOf(table.chestDrops ?: return)
    for (id in table.ids) {
        DropTableHandler.createNpcChest(id) { addSubTables(subTables) }
    }
}

/**
 * Groups [drops] by the identifier of their sub-table.
 */
fun subTablesOf(drops: List<StaticNpcDrop>): ListMultimap<Int, StaticNpcDrop> {
    val subTables = ArrayListMultimap.create<Int, StaticNpcDrop>()
    for (drop in drops) {
        subTables.put(drop.table, drop)
    }
    return subTables
}

/**
 * Sets how often monsters give their unique drops, to what `game.unique_drops` in `luna.jsonc` says.
 *
 * @param chosen The unique drops that somebody chose, by the ids of their NPCs.
 */
fun loadUniques(chosen: Map<Int, Set<Int>>) {
    val multipliers = DropMultipliers.configured()
    DropTableHandler.chosenUniques = chosen
    DropTableHandler.multipliers = multipliers
    val tables = DropTableHandler.getNpcDropTables()
    for (name in multipliers.monsters.keys) {
        if (tables.uniquesOf(name).isEmpty()) {
            logger.warn("game.unique_drops.monsters names '{}', but no monster of that name has unique drops.", name)
        }
    }
}

/**
 * Builds and registers a single NPC drop table definition in the DSL.
 *
 * This applies any configured generic rare table first, then emits one DSL sub-table for every unique grouped table ID
 * found in [subTables]. Noted drops are emitted inside a dedicated `noted { ... }` block.
 *
 * @param table The top-level NPC drop definition being loaded.
 * @param subTables All drops grouped by their table identifier.
 */
fun loadTable(table: StaticNpcDropTable, subTables: ListMultimap<Int, StaticNpcDrop>) {
    for (id in table.ids) {
        DropTableHandler.createNpc(id) {
            // Load generic Ring of Wealth-based drop tables.
            table.gemChance?.let { tables += GenericDropTables.gemDropTable(it) }
            table.rareChance?.let { tables += GenericDropTables.rareDropTable(it) }
            when (table.rare) {
                "GEM" -> tables += GenericDropTables.gemDropTable(chance = 2 of 128)
                "RARE" -> tables += GenericDropTables.rareDropTable(chance = 5 of 128)
            }
            addSubTables(subTables)
        }
    }
}

/**
 * Adds one DSL table for every sub-table in [subTables].
 */
fun MergedDropTableReceiver.addSubTables(subTables: ListMultimap<Int, StaticNpcDrop>) {
    for (entry in subTables.asMap().entries) {
        if (entry.value.any { it.shared != null }) {
            tables += StaticNpcDropRoll(entry.value.toList())
            continue
        }
        table {
            val noted = ArrayList<StaticNpcDrop>()

            for (drop in entry.value) {
                if (!drop.isInCache()) {
                    continue
                }
                if (drop.noted) {
                    noted += drop
                    continue
                }
                // Add regular, non-noted items to this sub-table.
                drop.id.x(getAmountRange(drop.quantity)).chance(drop.rarity)
            }

            noted {
                for (drop in noted) {
                    // The data names the item itself, so a noted drop has to look up its note.
                    noteId(drop.id).x(getAmountRange(drop.quantity)).chance(drop.rarity)
                }
            }
        }
    }
}

/**
 * Returns the id of the note of the item [id], or [id] if it has none or is a note already.
 */
fun noteId(id: Int): Int = ItemDefinition.ALL.get(id).map { it.notedId.orElse(id) }.orElse(id)

/**
 * Parses a JSON quantity string into an inclusive [IntRange].
 *
 * Supported formats are either a single integer such as `"5"` or a hyphenated range such as `"1-3"`.
 *
 * @param amount The serialized quantity string.
 * @return The parsed inclusive quantity range.
 * @throws NumberFormatException If the quantity format is invalid.
 */
fun getAmountRange(amount: String): IntRange {
    return if (amount.contains("-")) {
        /**
         * Convert a hyphenated quantity range to an [IntRange].
         */
        val split = amount.split("-").map { it.toInt() }
        split[0]..split[1]
    } else {
        /**
         * Convert a single fixed quantity to a one-value [IntRange].
         */
        val intAmount = amount.toInt()
        intAmount..intAmount
    }
}

/*
   Loads all NPC drop tables from the configured JSON file during server launch.

   The JSON is read asynchronously on the task pool, then the parsed data is applied on the game executor so that
   registration occurs on the game thread.
 */
on(ServerLaunchEvent::class) {
    val dropsPath = Paths.get("data", "game", "def", "npcs", "drops.jsonc")
    CompletableFuture
        .supplyAsync({ GsonUtils.GSON.fromJson(AreaFiles.read(dropsPath), Array<StaticNpcDropTable>::class.java) to StaticUniqueDrops.read() },
                     taskPool)
        .thenAcceptAsync({ (drops, uniques) ->
                             load(drops)
                             loadUniques(uniques)
                         }, gameService.gameExecutor)
        .exceptionally { logger.error("Error while parsing NPC drops.", it); null }
}
