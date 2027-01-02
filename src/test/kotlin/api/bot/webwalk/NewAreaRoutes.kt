package api.bot.webwalk

import api.bot.action.trading.BotMarketplace
import api.bot.webwalk.areas.AreaRoutes
import api.bot.webwalk.generate.*
import api.bot.zone.SubZone
import api.bot.zone.Zone
import engine.obj.LadderDestination
import game.bot.scripts.TreasureTrailBotScript
import game.content.treasureTrails.TrailClues
import game.obj.entrances.Entrance
import game.obj.resource.harvestable.FlaxResource
import game.skill.crafting.textileCrafting.TextileType
import game.skill.mining.Ore
import game.skill.smithing.Smithing
import game.skill.woodcutting.cutTree.Tree
import game.skill.woodcutting.cutTree.TreeStump
import io.github.classgraph.ClassGraph
import io.luna.LunaContext
import io.luna.game.cache.codec.ItemDefinitionDecoder
import io.luna.game.cache.codec.MapDecoder
import io.luna.game.cache.codec.ObjectDefinitionDecoder
import io.luna.game.cache.codec.VarBitDefinitionDecoder
import io.luna.game.cache.codec.VarpDefinitionDecoder
import io.luna.game.model.Direction
import io.luna.game.model.EntityType
import io.luna.game.model.Position
import io.luna.game.model.def.GameObjectDefinition
import io.luna.game.model.mob.interact.InteractionPolicy
import io.luna.game.model.path.route.RouteStrategy
import io.luna.game.model.path.route.StepValidator
import io.luna.game.plugin.PluginBootstrap
import java.nio.file.Path

/**
 * Loads the real map and walks from the 377 map into each imported area and out again, through the doors, passages and
 * barriers that the web gives to bots. Where bots have work to do, it counts the trees, rocks and stations in reach.
 * The checks are split into [PARTS] parts, which have nothing to do with each other. `./gradlew checkAreaRoutes` runs each in a
 * process of its own, because definitions and script bindings can only be loaded once. Darkmeyer is left out, because the way there leads over ladders.
 *
 * The first areas are listed here. Every other one has an [AreaRoutes] of its own.
 *
 * @author cbartram
 */
object NewAreaRoutes {

    /**
     * Where the walks start on the 377 map, with the places that they lead to on foot.
     */
    private val ROUTES = mapOf(
        Position(2240, 3250) to listOf(SubZone.TYRAS_CAMP, SubZone.ZUL_ANDRA_TOWN, SubZone.PRIFDDINAS_CENTRE,
                                       SubZone.GWENITH, SubZone.PRIFDDINAS_YEWS, SubZone.PRIFDDINAS_GATE_YEWS,
                                       SubZone.PRIFDDINAS_MAGICS, SubZone.PRIFDDINAS_TEAKS,
                                       SubZone.PRIFDDINAS_MAHOGANIES, SubZone.PRIFDDINAS_SMITHY,
                                       SubZone.PRIFDDINAS_SPINNING_WHEEL, SubZone.PRIFDDINAS_FLAX,
                                       SubZone.PRIFDDINAS_COAST_FISHING, SubZone.PRIFDDINAS_FARM,
                                       SubZone.GWENITH_FISHING, SubZone.GWENITH_MAPLES, SubZone.GWENITH_GOLD_ROCKS),
        Position(2560, 2960) to listOf(SubZone.CORSAIR_COVE_TOWN, SubZone.CORSAIR_COVE_RESOURCE_AREA,
                                       SubZone.MYTHS_GUILD, SubZone.CORSAIR_RESOURCE_YEWS,
                                       SubZone.CORSAIR_RESOURCE_MAPLES, SubZone.CORSAIR_RESOURCE_FISHING,
                                       SubZone.CORSAIR_COVE_FISHING, SubZone.MYTHS_GUILD_MAGICS),
        Position(3426, 2900) to listOf(SubZone.MENAPHOS, SubZone.UNKAH, SubZone.TOMBS_OF_AMASCUT_ENTRANCE,
                                       SubZone.UNKAH_MINE, SubZone.MENAPHOS_COAST_FISHING, SubZone.NECROPOLIS_MINE,
                                       SubZone.NECROPOLIS_QUARRY, SubZone.NECROPOLIS_TEAKS,
                                       SubZone.DESERT_COAST_TEAKS, SubZone.DESERT_COAST_MAHOGANIES),
        Position(3660, 3516) to listOf(SubZone.THEATRE_OF_BLOOD_ENTRANCE, SubZone.SLEPE_TOWN,
                                       SubZone.PORT_PHASMATYS_YEWS, SubZone.SLEPE_ROAD_YEWS,
                                       SubZone.PHASMATYS_FOREST_HOLLOW_TREES, SubZone.PHASMATYS_SWAMP_CRABS,
                                       SubZone.PHASMATYS_FOREST_SWAMP_CRABS),
        Position(2358, 3640) to listOf(SubZone.PISCATORIS_WOODS),
        Position(3236, 9858) to listOf(SubZone.SCURRIUS_LAIR),
        Position(3222, 3219) to listOf(SubZone.GRAND_EXCHANGE, SubZone.VARROCK_MARKETPLACE, SubZone.VARROCK_SQUARE, SubZone.HOME,
                                       SubZone.VARROCK_HOME_GATHERING, SubZone.VARROCK_EAST_BANK,
                                       SubZone.VARROCK_SW_MINE, SubZone.VARROCK_SE_MINE, SubZone.LUMBER_YARD_YEWS,
                                       SubZone.VARROCK_PALACE_YEWS, SubZone.WEST_VARROCK_TREES,
                                       SubZone.EAST_EDGEVILLE_TREES, SubZone.VARROCK_TEA_STALL,
                                       SubZone.VARROCK_DARK_WIZARDS, SubZone.EAST_VARROCK_UNICORNS))

    /**
     * What bots work at in the new areas, and how many of it a bot has to be able to reach.
     */
    private val WORK by lazy {
        fun trees(tree: Tree) = TreeStump.ALIVE_TREE_MAP[tree]
        fun rocks(vararg ores: Ore) = ores.flatMap { Ore.ORE_MAP[it] }.toSet()
        mapOf(SubZone.PRIFDDINAS_YEWS to (trees(Tree.YEW) to 3), SubZone.PRIFDDINAS_GATE_YEWS to (trees(Tree.YEW) to 3),
              SubZone.PRIFDDINAS_MAGICS to (trees(Tree.MAGIC) to 4), SubZone.PRIFDDINAS_TEAKS to (trees(Tree.TEAK) to 3),
              SubZone.PRIFDDINAS_MAHOGANIES to (trees(Tree.MAHOGANY) to 3),
              SubZone.GWENITH_MAPLES to (trees(Tree.MAPLE) to 5),
              SubZone.GWENITH_GOLD_ROCKS to (rocks(Ore.GOLD) to 5),
              SubZone.CORSAIR_RESOURCE_YEWS to (trees(Tree.YEW) to 3),
              SubZone.CORSAIR_RESOURCE_MAPLES to (trees(Tree.MAPLE) to 4),
              SubZone.MYTHS_GUILD_MAGICS to (trees(Tree.MAGIC) to 4),
              SubZone.PORT_PHASMATYS_YEWS to (trees(Tree.YEW) to 3), SubZone.SLEPE_ROAD_YEWS to (trees(Tree.YEW) to 4),
              SubZone.PHASMATYS_FOREST_HOLLOW_TREES to (trees(Tree.HOLLOW) to 5),
              SubZone.NECROPOLIS_TEAKS to (trees(Tree.TEAK) to 5), SubZone.DESERT_COAST_TEAKS to (trees(Tree.TEAK) to 2),
              SubZone.DESERT_COAST_MAHOGANIES to (trees(Tree.MAHOGANY) to 2),
              SubZone.PISCATORIS_WOODS to (trees(Tree.OAK) to 3),
              SubZone.WEST_VARROCK_TREES to (trees(Tree.OAK) to 10),
              SubZone.EAST_EDGEVILLE_TREES to (trees(Tree.NORMAL) to 10),
              SubZone.LUMBER_YARD_YEWS to (trees(Tree.YEW) to 2),
              SubZone.VARROCK_PALACE_YEWS to (trees(Tree.YEW) to 3),
              SubZone.VARROCK_SW_MINE to (rocks(Ore.CLAY, Ore.TIN, Ore.IRON, Ore.SILVER) to 10),
              SubZone.VARROCK_SE_MINE to (rocks(Ore.COPPER, Ore.TIN, Ore.IRON) to 15),
              SubZone.HOME to (Smithing.ANVIL_OBJECTS to 1),
              SubZone.UNKAH_MINE to (rocks(Ore.IRON, Ore.SILVER, Ore.COAL) to 7),
              SubZone.NECROPOLIS_MINE to (rocks(Ore.IRON, Ore.COAL) to 7),
              SubZone.NECROPOLIS_QUARRY to (rocks(Ore.SANDSTONE, Ore.GRANITE) to 8),
              SubZone.PRIFDDINAS_SMITHY to (Smithing.ANVIL_OBJECTS + Smithing.FURNACE_OBJECTS to 4),
              SubZone.PRIFDDINAS_SPINNING_WHEEL to (TextileType.SPINNING_WHEEL.objectIds to 1),
              SubZone.PRIFDDINAS_FLAX to (GameObjectDefinition.ALL.filterNotNull().filter(FlaxResource::isResource)
                  .map { it.id() }.toSet() to 10))
    }

    /**
     * The routes of the areas that have a file of their own, in the order of their names.
     */
    private val AREAS by lazy {
        ClassGraph().enableClassInfo().acceptPackages(AreaRoutes::class.java.packageName).scan().use { found ->
            found.getClassesImplementing(AreaRoutes::class.java.name).loadClasses(AreaRoutes::class.java)
                .sortedBy { it.name }.map { requireNotNull(it.kotlin.objectInstance) { "${it.name} has to be an object" } }
        }
    }

    /**
     * How many parts the checks are split into. The routes and the anchors are shared out between them, and each of the
     * other checks belongs to one of them.
     */
    const val PARTS = 4

    private val STEPS = listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1, -1 to -1, -1 to 1, 1 to -1, 1 to 1)

    @JvmStatic
    fun main(args: Array<String>) {
        val part = args.single().toInt()
        require(part in 0 until PARTS) { "There is no part $part." }
        var code = 1
        try {
            val context = LunaContext::class.java.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
            PluginBootstrap::class.java.getDeclaredMethod("setBindings", LunaContext::class.java).apply {
                isAccessible = true
                invoke(null, context)
            }
            val cache = context.cache
            cache.open()
            cache.runDecoders(context, ItemDefinitionDecoder(), ObjectDefinitionDecoder(), VarBitDefinitionDecoder(), VarpDefinitionDecoder(),
                              MapDecoder())
            cache.waitForDecoders()
            context.world.collisionManager.build(false)
            val problems = problems(context, part)
            problems.forEach { println("PROBLEM $it") }
            println("${problems.size} problems in part $part")
            code = if (problems.isEmpty()) 0 else 1
        } catch (failure: Throwable) {
            failure.printStackTrace()
        } finally {
            Runtime.getRuntime().halt(code)
        }
    }

    /**
     * The clues that name furniture which no longer stands on their tile, and the digging spots that nobody can stand
     * on any more, such as after a square was replaced.
     */
    private fun clueProblems(context: LunaContext): List<String> {
        val placed = context.world.objects.staticIterator().asSequence().groupBy { it.position }
        return TrailClues.all.mapNotNull { clue ->
            val tile = clue.position ?: return@mapNotNull null
            if (clue.kind == null && clue.targetObjects.isEmpty()) {
                val stuck = clue.npcId == -1 && STEPS.none { (dx, dy) ->
                    context.world.collisionManager.traversable(tile, EntityType.PLAYER, Direction.between(tile, tile.translate(dx, dy)))
                }
                return@mapNotNull if (stuck) "clue ${clue.id} is dug up at $tile, which nobody can stand on" else null
            }
            val there = placed[tile].orEmpty() + placed[tile.translate(0, 0, 1)].orEmpty()
                .filter { context.world.collisionManager.isLoweredOnto(it, tile.z) }
            if (there.any { TreasureTrailBotScript.objectOption(clue, it.id) != null }) null
            else "clue ${clue.id} finds nothing to search at $tile, where ${there.map { "${it.id} ${it.def().name}" }} stand"
        }
    }

    /**
     * The deposit boxes that nothing can be put into, such as when an area takes the option off an object that another
     * area has too.
     */
    private fun depositBoxProblems(context: LunaContext) =
        context.world.objects.staticIterator().asSequence()
            .filter { it.def().name.equals("Bank deposit box", ignoreCase = true) && "Deposit" !in it.def().actions }
            .map { "the deposit box ${it.id} at ${it.position} has no option to use it" }.toList()

    /**
     * The cave and dungeon entrances of [Entrance], from each tile that they are used from to the tile they lead to.
     */
    private fun entranceWays(context: LunaContext) =
        context.world.objects.staticIterator().asSequence().filter { it.id in Entrance.BY_ID }.flatMap { obj ->
            val entrance = Entrance.forObject(obj.id, obj.position) ?: return@flatMap emptySequence()
            val stands = entrance.useFrom.ifEmpty { EntranceStands.of(obj, context.world) }
                .filter { context.world.collisionManager.reached(it, obj, InteractionPolicy.STANDARD_SIZE) }
            stands.asSequence().map { it to entrance.landing.from(it) }
                .filter { (from, to) -> from != to && LadderDestination.canLand(to) }
        }.toList()

    private fun problems(context: LunaContext, part: Int): List<String> {
        val problems = ArrayList<String>()
        val table = context.cache.mapIndexTable
        val report = GenerationReport()
        val objects = ArrayList(context.world.objects.staticIterator().asSequence()
                                    .filter { it.id in AreaPassageSpec.ids }.toList())
        CharterShores.placeBoat()?.let { objects += it }
        val passages = AreaPassageSpec.gather(objects, report)
        problems += report.skipped
        val forests = WebWalkCrossingGenerator.generate(table, listOf(ArandarCrossingSpec.FOREST,
            ArandarCrossingSpec.LOGS, ArandarCrossingSpec.TRIPWIRES))
        problems += forests.report.skipped
        val doors = WebWalkDoorGenerator.readDoors(Path.of("data", "game", "world", "doors"))
        val (obstacles, _) = WebWalkDoorGenerator.generate(table, doors.associate { it.closed to it.type }, doors,
            doors.filter { it.swing == WebWalkDoorGenerator.Swing.SINGLE }.map { it.closed }.toSet())

        val links = HashMap<Position, MutableList<Position>>()
        fun link(from: Position, to: Position) { links.getOrPut(from) { ArrayList() } += to }
        for (edge in passages) link(edge.from, edge.to)
        for ((from, to) in entranceWays(context)) link(from, to)
        for ((from, to) in AREAS.flatMap { it.climbs }) link(from, to)
        // The way into the Shade catacombs, whose doors open with a script of their own, and the doors inside of them,
        // which have no entry in the door files.
        link(Position(3485, 3322), Position(3493, 9725))
        for (door in context.world.objects.staticIterator().asSequence().filter { it.id in 4106..4109 }) {
            if (door.position == Entrance.SHADE_CATACOMBS_OUT.position) continue
            val across = door.position.translate(1, door.direction.toNormalDirection())
            link(door.position, across)
            link(across, door.position)
        }
        for (edge in obstacles + forests.obstacles) {
            link(edge.from, edge.to)
            link(edge.to, edge.from)
        }

        val view = context.world.collisionManager.view(true)
        fun reach(start: Position): Set<Position> {
            val seen = hashSetOf(start)
            val queue = ArrayDeque(listOf(start))
            while (queue.isNotEmpty()) {
                val at = queue.removeFirst()
                val next = STEPS.filter { (dx, dy) ->
                    StepValidator.canTravel(view, at.z, at.x, at.y, dx, dy, 1, 0, RouteStrategy.NORMAL)
                }.map { (dx, dy) -> at.translate(dx, dy) } + links[at].orEmpty()
                next.forEach { if (seen.add(it)) queue.addLast(it) }
            }
            return seen
        }
        val work = AREAS.fold(WORK) { all, area -> all + area.work }
        val placed = context.world.objects.staticIterator().asSequence()
            .filter { obj -> work.any { (area, targets) -> obj.id in targets.first && obj.position in area.area } }.toList()
        val routes = ROUTES.toList() + AREAS.flatMap { it.routes.toList() }
        fun <T> share(all: List<T>) = all.subList(all.size * part / PARTS, all.size * (part + 1) / PARTS)
        val trips = routes.flatMap { (start, areas) -> areas.map { start to it } }
        for ((start, areas) in share(trips).groupBy({ it.first }, { it.second })) {
            val out = reach(start)
            for (area in areas) {
                if (area.inside !in area.area) problems += "$area does not contain its own arrival"
                if (area.inside !in out) problems += "$area cannot be reached from $start"
                else if (start !in reach(area.inside)) problems += "there is no way from $area back to $start"
                val (ids, needed) = work[area] ?: continue
                val workable = placed.filter { it.id in ids && it.position in area.area }.count { obj ->
                    (-1..obj.sizeX()).any { dx -> (-1..obj.sizeY()).any { dy ->
                        val stand = obj.position.translate(dx, dy)
                        stand in out && context.world.collisionManager.reached(stand, obj, InteractionPolicy.STANDARD_SIZE)
                    } }
                }
                if (workable < needed) problems += "only $workable of $needed targets of $area are in reach"
            }
        }
        for ((start, ends) in share(AREAS.flatMap { it.tiles.toList() })) {
            val out = reach(start)
            for (end in ends) {
                if (end !in out) problems += "$end cannot be reached from $start"
                else if (start !in reach(end)) problems += "there is no way from $end back to $start"
            }
        }
        if (part == 0) problems += clueProblems(context)
        if (part == 1) {
            val floor = BotMarketplace.VARROCK.positions
            val cutOff = floor - reach(BotMarketplace.VARROCK.arrival)
            if (floor.size < 400) problems += "traders have only ${floor.size} tiles in the Grand Exchange"
            if (cutOff.isNotEmpty()) problems += "traders cannot reach $cutOff in the Grand Exchange"
        }
        if (part == 2) problems += CharterShores.problems(::reach)
        if (part == 3) problems += depositBoxProblems(context)
        val anchors = listOf(Zone.PRIFDDINAS, Zone.ZUL_ANDRA, Zone.CORSAIR_COVE, Zone.VER_SINHAZA, Zone.SLEPE)
        for (zone in share(anchors + AREAS.flatMap { it.anchors })) {
            if (routes.none { (start, _) -> zone.anchor in reach(start) }) problems += "the anchor of $zone cannot be reached"
        }
        return problems
    }
}
