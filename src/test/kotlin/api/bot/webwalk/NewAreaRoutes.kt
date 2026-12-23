package api.bot.webwalk

import api.bot.webwalk.generate.*
import api.bot.zone.SubZone
import api.bot.zone.Zone
import io.luna.LunaContext
import io.luna.game.cache.codec.MapDecoder
import io.luna.game.cache.codec.ObjectDefinitionDecoder
import io.luna.game.cache.codec.VarBitDefinitionDecoder
import io.luna.game.cache.codec.VarpDefinitionDecoder
import io.luna.game.model.Position
import io.luna.game.model.path.route.RouteStrategy
import io.luna.game.model.path.route.StepValidator
import io.luna.game.plugin.PluginBootstrap
import java.nio.file.Path

/**
 * Loads the real map and walks from the 377 map into each imported area and out again, through the doors, passages and
 * barriers that the web gives to bots. [NewAreaRoutesTest] runs it in a process of its own, because definitions and
 * script bindings can only be loaded once. Darkmeyer is left out, because the way there leads over ladders.
 *
 * @author cbartram
 */
object NewAreaRoutes {

    /**
     * Where the walks start on the 377 map, with the places that they lead to on foot.
     */
    private val ROUTES = mapOf(
        Position(2240, 3250) to listOf(SubZone.TYRAS_CAMP, SubZone.ZUL_ANDRA_TOWN, SubZone.PRIFDDINAS_CENTRE,
                                       SubZone.GWENITH),
        Position(2560, 2960) to listOf(SubZone.CORSAIR_COVE_TOWN, SubZone.CORSAIR_COVE_RESOURCE_AREA,
                                       SubZone.MYTHS_GUILD),
        Position(3426, 2900) to listOf(SubZone.MENAPHOS, SubZone.UNKAH, SubZone.TOMBS_OF_AMASCUT_ENTRANCE),
        Position(3660, 3516) to listOf(SubZone.THEATRE_OF_BLOOD_ENTRANCE, SubZone.SLEPE_TOWN),
        Position(2358, 3640) to listOf(SubZone.PISCATORIS_WOODS),
        Position(3236, 9858) to listOf(SubZone.SCURRIUS_LAIR))

    /**
     * Says so when the walks are done. Everything printed after a "PROBLEM" is a failure.
     */
    const val DONE = "ROUTES DONE"
    const val PROBLEM = "PROBLEM"

    private val STEPS = listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1, -1 to -1, -1 to 1, 1 to -1, 1 to 1)

    @JvmStatic
    fun main(args: Array<String>) {
        val context = LunaContext::class.java.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
        PluginBootstrap::class.java.getDeclaredMethod("setBindings", LunaContext::class.java).apply {
            isAccessible = true
            invoke(null, context)
        }
        val cache = context.cache
        cache.open()
        cache.runDecoders(context, ObjectDefinitionDecoder(), VarBitDefinitionDecoder(), VarpDefinitionDecoder(),
                          MapDecoder())
        cache.waitForDecoders()
        context.world.collisionManager.build(false)
        problems(context).forEach { println("$PROBLEM $it") }
        println(DONE)
        Runtime.getRuntime().halt(0)
    }

    private fun problems(context: LunaContext): List<String> {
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
        for ((start, areas) in ROUTES) {
            val out = reach(start)
            for (area in areas) {
                if (area.inside !in area.area) problems += "$area does not contain its own arrival"
                if (area.inside !in out) problems += "$area cannot be reached from $start"
                else if (start !in reach(area.inside)) problems += "there is no way from $area back to $start"
            }
        }
        problems += CharterShores.problems(::reach)
        for (zone in listOf(Zone.PRIFDDINAS, Zone.ZUL_ANDRA, Zone.CORSAIR_COVE, Zone.VER_SINHAZA, Zone.SLEPE)) {
            if (ROUTES.keys.none { zone.anchor in reach(it) }) problems += "the anchor of $zone cannot be reached"
        }
        return problems
    }
}
