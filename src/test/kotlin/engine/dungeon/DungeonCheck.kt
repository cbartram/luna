package engine.dungeon

import engine.controllers.MultiCombatAreaListener
import engine.controllers.WildernessLocatableController
import engine.obj.LadderDestination
import engine.obj.LadderType
import engine.obj.StairDestination
import game.obj.crossings.AreaCrossing
import game.obj.entrances.Entrance
import game.skill.agility.shortcut.AgilityShortcut
import io.luna.game.model.Direction
import io.luna.game.model.EntityType
import io.luna.game.model.Position
import io.luna.game.model.area.Area
import io.luna.game.model.area.SimpleBoxArea
import io.luna.game.model.def.NpcDefinition
import io.luna.game.model.`object`.GameObject
import io.luna.game.model.`object`.ObjectType
import io.luna.util.parser.AreaFiles
import io.luna.util.parser.impl.ImportedNpcs
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.extension

/**
 * A spawn of an NPC or an item.
 */
data class Spawn(val id: Int, val position: Position)

/**
 * Walks through one dungeon of [DungeonWorld] and lists what is wrong in it.
 *
 * The floor is flooded from every way in, with walls, solid objects, ladders, stairs and floors above 0. Doors that have
 * a script are walked through. Then the NPCs, item spawns, objects, tiles named in the code, music, multi combat and
 * the Wilderness of that floor are checked.
 *
 * @param npcs The NPC spawns of the whole world.
 * @param items The item spawns of the whole world.
 * @param named The tiles that the code names, with the file and line of each.
 * @author cbartram
 */
class DungeonCheck(private val dungeon: Dungeon, private val npcs: List<Spawn>, private val items: List<Spawn>,
                   private val named: List<Pair<Position, String>>) {

    companion object {

        /** The options of a wall that let a player through it. */
        private val PASS = setOf("open", "go-through", "pass", "pass-through", "walk-through", "push", "enter",
            "squeeze-through", "slash")

        private val WALLS = setOf(ObjectType.STRAIGHT_WALL, ObjectType.DIAGONAL_CORNER_WALL, ObjectType.WALL_CORNER,
            ObjectType.RECTANGLE_CORNER_WALL, ObjectType.DIAGONAL_WALL)

        /** The options that climb a ladder, as in `ladders.kts`. */
        private val LADDER = setOf("Climb", "Climb-up", "Climb-down", "Climb-Down")

        private val SIDES = listOf(Direction.WEST, Direction.EAST, Direction.NORTH, Direction.SOUTH)

        private val PAIR = Regex("""(?<![\d.])(\d{4})\s*,\s*(?:y\s*=\s*)?(\d{4,5})(?![\d.])(?:\s*,\s*(?:z\s*=\s*)?([0-3])(?![\d.]))?""")

        private fun read(path: String) = AreaFiles.read(Path.of(path)).map { it.asJsonObject }

        private fun at(json: com.google.gson.JsonObject): Position {
            val position = json.getAsJsonObject("position")
            return Position(position["x"].asInt, position["y"].asInt, position["z"].asInt)
        }

        fun npcSpawns() = read("data/game/world/npc_spawns.jsonc").map { Spawn(ImportedNpcs.idOf(it), at(it)) }

        fun itemSpawns() = read("data/game/world/item_spawns.json").map { Spawn(it["id"].asInt, at(it)) }

        /**
         * The tiles that the source of the server names, without the corners of rectangles.
         */
        fun namedTiles(): List<Pair<Position, String>> {
            val root = Path.of("src/main")
            return Files.walk(root).use { files ->
                files.filter { it.extension in setOf("kt", "kts", "java") }.sorted().toList()
            }.flatMap { file ->
                Files.readAllLines(file).withIndex().filterNot { (_, line) ->
                    val code = line.trim()
                    "Area" in code || code.startsWith("*") || code.startsWith("/")
                }.flatMap { (index, line) ->
                    PAIR.findAll(line).map {
                        val (x, y, z) = it.destructured
                        Position(x.toInt(), y.toInt(), z.ifEmpty { "0" }.toInt()) to
                                "${root.relativize(file).toString().replace('\\', '/')}:${index + 1}"
                    }.toList()
                }
            }
        }
    }

    /** Whether [p] lies in this area, on any floor when the area is of the ground floor. */
    private fun Area.covers(p: Position) = contains(Position(p.x, p.y, (this as? SimpleBoxArea)?.plane?.coerceAtLeast(0) ?: p.z))

    private val world = DungeonWorld.context.world
    private val table = DungeonWorld.context.cache.mapIndexTable
    private val handlers = DungeonWorld.handlers

    private val findings = LinkedHashMap<Triple<Check, Position, String>, Unit>()

    /** The floor that was reached, on the plane that players walk on. */
    private val reached = LinkedHashSet<Position>()

    /** The objects that lie on each tile, by the tile and the plane that players walk on. */
    private val objects = HashMap<Position, MutableList<GameObject>>()

    private fun find(check: Check, tile: Position, message: String) {
        findings[Triple(check, tile, message)] = Unit
    }

    private fun tileName(p: Position) = "${p.x}, ${p.y}, ${p.z}"

    private fun inside(p: Position) = dungeon.areas.any { it.covers(p) }

    /** The plane of the map that holds what a player on [p] walks on: one up under a bridge. */
    private fun stored(p: Position): Position =
        if (p.z < 3 && table.getTile(Position(p.x, p.y, 1)).isBridge) p.translate(0, 0, 1) else p

    private fun hasFloor(p: Position): Boolean =
        table.getTile(stored(p)).let { it.underlay != 0 || it.overlay != 0 }

    private fun canStep(from: Position, direction: Direction) =
        world.collisionManager.traversable(from, EntityType.PLAYER, direction)

    /** Whether a player can get onto [p] from a tile beside it. */
    private fun open(p: Position) = SIDES.any { canStep(p.translate(1, it), it.opposite()) }

    /** The tiles that [obj] covers, on the plane that players walk on. */
    private fun footprint(obj: GameObject): List<Position> {
        val turned = obj.direction.id % 2 == 1
        val wall = obj.objectType in WALLS
        val width = if (wall) 1 else if (turned) obj.sizeY() else obj.sizeX()
        val length = if (wall) 1 else if (turned) obj.sizeX() else obj.sizeY()
        val p = obj.position
        val lowered = p.z > 0 && table.getTile(Position(p.x, p.y, 1)).isBridge
        val z = if (lowered) p.z - 1 else p.z
        return (0 until width).flatMap { x -> (0 until length).map { y -> Position(p.x + x, p.y + y, z) } }
    }

    private fun options(obj: GameObject): List<Pair<Int, String>> =
        obj.def().actions.orEmpty().withIndex().filter { (_, name) ->
            !name.isNullOrBlank() && !name.equals("null", true) && !name.equals("Examine", true) && !name.equals("hidden", true)
        }.map { it.index to it.value }

    private fun handled(obj: GameObject) = options(obj).any { obj.id in handlers[it.first] }

    private fun beside(tiles: List<Position>): List<Position> =
        (tiles + tiles.flatMap { tile -> SIDES.map { tile.translate(1, it) } }).filter { it in reached }

    /** The objects that lie on [at], a tile of an entry. */
    private fun objectsOn(at: Position) = objects[at].orEmpty().filter { options(it).isNotEmpty() }

    private fun index() {
        for (obj in world.objects) {
            val tiles = footprint(obj)
            if (tiles.any { inside(it) }) {
                tiles.forEach { objects.getOrPut(it) { mutableListOf() }.add(obj) }
            }
        }
        // The objects of the ways in and out may stand on the surface, outside the areas.
        val entry = dungeon.waysIn.map { it.at } + dungeon.waysOut + dungeon.passages.map { it.at }
        for (obj in world.objects) {
            footprint(obj).filter { it in entry && !inside(it) }.forEach {
                objects.getOrPut(it) { mutableListOf() }.add(obj)
            }
        }
    }

    /** Takes the doors that a player walks through out of the collision. */
    private fun openDoors() {
        val doors = objects.values.flatten().distinct().filter { door ->
            (door.objectType in WALLS || options(door).any { it.second.equals("Slash", true) }) && footprint(door).none { tile -> dungeon.shut.any { it.at == tile } } &&
                    options(door).any { (index, name) -> name.lowercase() in PASS && door.id in handlers[index] }
        }
        doors.forEach { world.collisionManager.updateEntity(it, true) }
    }

    /** Where the server's own ladders, stairs and entrances take a player who uses [obj] while standing on [from]. */
    private fun destinations(obj: GameObject, from: Position): List<Position> {
        val found = mutableListOf<Position?>()
        val names = options(obj).map { it.second }
        try {
            val name = obj.def().name.orEmpty()
            val entrances = Entrance.BY_ID[obj.id]
            if (entrances != null) {
                entrances.firstOrNull { it.position == null || it.position == obj.position }
                    ?.let { found += it.landing.from(from) }
            } else if (name.equals("Ladder", true) || LadderType.isBamboo(obj.id)) {
                for (option in names.filter { it in LADDER }) {
                    if (option != "Climb-down" && option != "Climb-Down") {
                        found += LadderDestination.destination(obj, from, true)
                    }
                    if (option != "Climb-up") {
                        found += LadderDestination.destination(obj, from, false)
                    }
                }
            } else if (names.any { it.startsWith("Climb") || it.endsWith("-floor") } &&
                name.contains("stair", true)) {
                if (names.any { !it.equals("Climb-down", true) }) {
                    found += StairDestination.destination(obj, from, true)
                }
                if (names.any { !it.equals("Climb-up", true) }) {
                    found += StairDestination.destination(obj, from, false)
                }
            }
        } catch (failure: Exception) {
            find(Check.PASSAGE, obj.position, "using ${obj.def().name} fails: $failure")
        }
        return found.filterNotNull()
    }

    /** Where the crossings and agility shortcuts of the server take a player from [tile]. */
    private fun crossings(tile: Position): List<Position> {
        val lanes = AreaCrossing.entries.flatMap { it.lanes }.flatMap {
            listOf(it.outside to it.inside, it.inside to it.outside)
        }
        val shortcuts = AgilityShortcut.entries.flatMap { shortcut ->
            val ends = shortcut.ends
            if (shortcut.oneWay) listOf(ends.first() to ends.last())
            else ends.flatMap { from -> ends.filter { it != from }.map { from to it } }
        }
        return (lanes + shortcuts).filter { it.first == tile }.map { it.second }
    }

    private class Flood(val tiles: Set<Position>, val used: Set<GameObject>)

    private fun flood(start: Position): Flood {
        val tiles = LinkedHashSet<Position>()
        val used = LinkedHashSet<GameObject>()
        val queue = ArrayDeque<Position>()
        fun add(tile: Position) {
            if (tiles.add(tile)) {
                queue.add(tile)
            }
        }
        add(start)
        while (queue.isNotEmpty()) {
            val tile = queue.removeFirst()
            for (to in crossings(tile)) {
                if (inside(to) && open(to)) {
                    add(to)
                } else if (inside(to)) {
                    find(Check.PASSAGE, to, "the crossing at ${tileName(tile)} lands on ${tileName(to)}, " +
                            "which is not open")
                }
            }
            for (side in SIDES) {
                val next = tile.translate(1, side)
                if (next !in tiles && canStep(tile, side)) {
                    if (inside(next)) {
                        add(next)
                    } else {
                        find(Check.EDGE, next, "the floor leaves the areas of the dungeon at ${tileName(next)}, " +
                                "from ${tileName(tile)}")
                    }
                }
            }
            for (near in SIDES.map { tile.translate(1, it) } + tile) {
                for (obj in objects[near].orEmpty()) {
                    if (options(obj).isEmpty() || !used.add(obj)) {
                        continue
                    }
                    for (to in destinations(obj, tile)) {
                        if (!inside(to)) {
                            continue
                        }
                        if (open(to)) {
                            add(to)
                        } else {
                            find(Check.PASSAGE, to, "${obj.def().name} at ${tileName(obj.position)} lands on " +
                                    "${tileName(to)}, which is not open")
                        }
                    }
                    for (passage in dungeon.passages.filter { it.at in footprint(obj) }) {
                        if (inside(passage.to) && open(passage.to)) {
                            add(passage.to)
                        } else if (inside(passage.to)) {
                            find(Check.PASSAGE, passage.to, "the passage at ${tileName(passage.at)} lands on " +
                                    "${tileName(passage.to)}, which is not open")
                        }
                    }
                }
            }
        }
        return Flood(tiles, used)
    }

    private fun walk() {
        for (way in dungeon.waysIn) {
            val entry = "the way in at ${tileName(way.at)}"
            val thing = objectsOn(way.at).firstOrNull()
            if (thing == null) {
                find(Check.WAY_IN, way.at, "$entry has no object with an option")
            } else {
                if (!handled(thing)) {
                    find(Check.WAY_IN, way.at, "$entry, ${thing.def().name}, has no script")
                }
                val from = SIDES.map { way.at.translate(1, it) }.firstOrNull { open(it) } ?: way.at
                val script = destinations(thing, from)
                if (script.isNotEmpty() && script.none { it.isWithinDistance(way.landing, 3) && it.z == way.landing.z }) {
                    find(Check.WAY_IN, way.landing, "$entry should land on ${tileName(way.landing)}, but its script " +
                            "lands on ${script.joinToString { tileName(it) }}")
                }
            }
            if (!inside(way.landing) || !open(way.landing)) {
                find(Check.WAY_IN, way.landing, "$entry lands on ${tileName(way.landing)}, which is not open")
                continue
            }
            val flood = flood(way.landing)
            reached += flood.tiles
            if (dungeon.waysOut.none { out -> flood.used.any { out in footprint(it) } }) {
                find(Check.WAY_OUT, way.landing, "no way out can be reached from ${tileName(way.landing)}")
            }
        }
        for (out in dungeon.waysOut) {
            val thing = objectsOn(out).firstOrNull()
            when {
                thing == null -> find(Check.WAY_OUT, out, "the way out at ${tileName(out)} has no object with an option")
                !handled(thing) -> find(Check.WAY_OUT, out, "the way out at ${tileName(out)} has no script")
                beside(footprint(thing)).isEmpty() ->
                    find(Check.WAY_OUT, out, "the way out at ${tileName(out)} is not reached")
            }
        }
        for (passage in dungeon.passages) {
            val thing = objectsOn(passage.at).firstOrNull()
            if (thing == null || !handled(thing)) {
                find(Check.PASSAGE, passage.at, "the passage at ${tileName(passage.at)} has no object with a script")
            }
        }
        for (door in dungeon.shut) {
            val thing = objectsOn(door.at).firstOrNull()
            if (thing == null || !handled(thing) || beside(footprint(thing)).isEmpty()) {
                find(Check.PASSAGE, door.at, "the shut door at ${tileName(door.at)} is not a door with a script " +
                        "that can be reached")
            }
        }
    }

    private fun ground() {
        for (tile in reached.filterNot { hasFloor(it) }) {
            find(Check.BLACK_GROUND, tile, "black ground without a floor is reached at ${tileName(tile)}")
        }
    }

    private fun creatures() {
        val taken = HashMap<Position, Int>()
        for (spawn in npcs.filter { inside(it.position) }) {
            val size = NpcDefinition.ALL.retrieve(spawn.id).size
            val p = spawn.position
            val tiles = (0 until size).flatMap { x -> (0 until size).map { y -> p.translate(x, y) } }
            val name = NpcDefinition.ALL.retrieve(spawn.id).name
            // A fishing spot is in the water and is used from the floor beside it.
            val inWater = name == "Fishing spot" && beside(listOf(p)).isNotEmpty()
            tiles.firstOrNull { !inWater && it !in reached }?.let {
                find(Check.NPC, p, "$name at ${tileName(p)} (size $size) stands on ${tileName(it)}, " +
                        "which is not reached floor")
            }
            tiles.firstOrNull { it in taken }?.let {
                find(Check.NPC, p, "$name at ${tileName(p)} stands inside of another NPC on ${tileName(it)}")
            }
            tiles.forEach { taken[it] = spawn.id }
        }
        for (spawn in items.filter { inside(it.position) }) {
            val p = spawn.position
            // An item may lie on a table, which a player uses from beside it.
            val onFurniture = objects[p].orEmpty().isNotEmpty() && beside(listOf(p)).isNotEmpty()
            if (p !in reached && !onFurniture) {
                find(Check.ITEM, p, "item ${spawn.id} at ${tileName(p)} does not lie on reached floor")
            }
        }
    }

    private fun code() {
        for ((tile, place) in named) {
            if (!inside(tile) || tile in reached) {
                continue
            }
            // A tile of the code may be the stored one of an object under a bridge.
            val shown = if (tile.z > 0 && stored(tile.translate(0, 0, -1)) == tile) tile.translate(0, 0, -1) else tile
            val used = objects[shown].orEmpty().any { beside(footprint(it)).isNotEmpty() } ||
                    npcs.any { it.position == tile && beside(listOf(tile)).isNotEmpty() }
            if (!used) {
                find(Check.NAMED_TILE, tile, "${tileName(tile)}, named in $place, is not reached floor")
            }
        }
    }

    private fun scripts() {
        for (obj in objects.values.flatten().distinct()) {
            if (beside(footprint(obj)).isEmpty()) {
                continue
            }
            for ((index, name) in options(obj)) {
                if (obj.id !in handlers[index]) {
                    find(Check.HANDLER, obj.position, "${obj.def().name} at ${tileName(obj.position)} has no " +
                            "script for \"$name\"")
                }
            }
        }
    }

    private fun places() {
        for (tile in reached) {
            val square = tile.x / 64 to tile.y / 64
            if (square !in DungeonWorld.trackedSquares) {
                find(Check.MUSIC, tile, "square ${square.first},${square.second} has no music track")
            }
            val multi = MultiCombatAreaListener.computeLocatables().any { it.contains(tile) }
            if (multi != dungeon.multiCombat.any { it.covers(tile) }) {
                find(Check.MULTI, tile, "${tileName(tile)} is ${if (multi) "" else "not "}multi combat, " +
                        "the entry says otherwise")
            }
            val wild = WildernessLocatableController.levelAt(tile) > 0
            if (wild != dungeon.wilderness.any { it.covers(tile) }) {
                find(Check.WILDERNESS, tile, "${tileName(tile)} is ${if (wild) "" else "not "}Wilderness, " +
                        "the entry says otherwise")
            }
        }
    }

    /** The tiles beside the floor that nobody can step onto. */
    private fun walls(): Sequence<Position> = reached.asSequence().flatMap { tile ->
        SIDES.asSequence().map { tile.translate(1, it) }.filter { it !in reached && inside(it) && !open(it) }
    }

    /** A wall or solid object beside the floor of the last run. */
    fun wall(): Position = walls().first()

    /** A tile of black ground that is shut, beside the floor of the last run. */
    fun blackWall(): Position = walls().first { !hasFloor(it) }

    /** Prints what is in the reached floor, to write an entry. */
    fun explore() {
        Files.writeString(Path.of("../scratch/reached-${dungeon.name}.txt"),
            reached.joinToString("\n") { "${it.x} ${it.y} ${it.z}" })
        for ((check, tile, message) in findings.keys) {
            if (check != Check.NPC && check != Check.ITEM && check != Check.NAMED_TILE && check != Check.HANDLER) continue
            if (check == Check.HANDLER) continue
            val near = reached.filter { it.z == tile.z }.minOfOrNull { maxOf(kotlin.math.abs(it.x - tile.x), kotlin.math.abs(it.y - tile.y)) }
            println("diag $check ${tileName(tile)} floor ${hasFloor(tile)} open ${open(tile)} near $near on " +
                    objects[tile].orEmpty().joinToString { "${it.def().name} ${it.objectType} ${options(it).map { o -> o.second }}" } +
                    " spawns " + npcs.filter { it.position == tile }.map { it.id })
        }
        for (way in dungeon.waysIn) {
            val p = way.landing
            println("landing ${tileName(p)} floor ${hasFloor(p)} stored ${tileName(stored(p))} flags " +
                    world.collisionManager.view(false).get(p.x, p.y, p.z) + " steps " +
                    SIDES.filter { canStep(p, it) } + " from " + SIDES.filter { canStep(p.translate(1, it), it.opposite()) } +
                    " objects " + world.objects.filter { it.position.x == p.x && it.position.y == p.y }.map { "${it.position.z} ${it.id} ${it.def().name} ${it.objectType}" })
        }
        println("reached ${reached.size}")
        reached.groupBy { it.z }.forEach { (z, t) ->
            println("plane $z: ${t.size} tiles, x ${t.minOf { it.x }}..${t.maxOf { it.x }}, y ${t.minOf { it.y }}..${t.maxOf { it.y }}")
        }
        for (way in dungeon.waysIn) {
            println("at ${tileName(way.at)}: " + world.objects.filter { it.position.isWithinDistance(way.at, 2) && it.position.z == way.at.z && options(it).isNotEmpty() }
                .joinToString { "${tileName(it.position)} ${it.def().name} ${options(it)}" })
        }
        println("x>2943: " + reached.filter { it.x > 2943 }.let { t -> if (t.isEmpty()) "none" else "${t.size} to ${t.maxOf { it.x }},${t.minOf { it.y }}..${t.maxOf { it.y }}" })
        val surface = world.objects.filter { o -> dungeon.waysIn.any { it.at.isWithinDistance(o.position, 4) && it.at.z == o.position.z } ||
                dungeon.waysOut.any { it.isWithinDistance(o.position, 4) && it.z == o.position.z } }
        for (obj in (surface + objects.values.flatten().filter { beside(footprint(it)).isNotEmpty() }).distinct()) {
            val name = obj.def().name.orEmpty()
            if (options(obj).isEmpty()) continue
            val way = Regex("ladder|stair|rope|manhole|trapdoor|cave|entrance|exit|passage|steps|bars|gate|door|hole|pipe|stile|rock", RegexOption.IGNORE_CASE)
            if (way.containsMatchIn(name)) {
                println("  ${tileName(obj.position)} ${obj.id} $name ${options(obj).map { "${it.second}${if (obj.id in handlers[it.first]) "" else "(none)"}" }}")
            }
        }
    }

    /**
     * Runs the check.
     *
     * @param sabotage Breaks something before the floor is walked, for [Broken].
     * @return What is wrong, one line for each kind of finding, with the tiles that it names.
     */
    fun run(sabotage: () -> Unit = {}): List<String> {
        index()
        openDoors()
        sabotage()
        walk()
        ground()
        creatures()
        code()
        scripts()
        places()
        val used = HashSet<Allowed>()
        val wrong = findings.keys.filter { (check, tile, _) ->
            val exceptions = dungeon.allowed.filter { it.check == check && it.area.covers(tile) }
            used += exceptions
            exceptions.isEmpty()
        }
        return wrong.groupBy { it.first }.map { (check, list) ->
            "$check (${list.size}): " + list.take(12).joinToString("; ") { it.third } +
                    if (list.size > 12) "; and ${list.size - 12} more" else ""
        } + (dungeon.allowed - used).map { "the exception for ${it.check} (${it.reason}) is not needed: ${it.area}" }
    }
}
