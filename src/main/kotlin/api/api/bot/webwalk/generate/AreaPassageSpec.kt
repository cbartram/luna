package api.bot.webwalk.generate

import api.bot.webwalk.model.EdgeType
import api.bot.webwalk.model.Requirements
import api.bot.webwalk.walk.crossing.AreaPassageCrossing
import api.predef.*
import engine.controllers.ResourceArea
import engine.controllers.WildernessDitch
import engine.obj.LadderDestination
import game.obj.crossings.AreaCrossing
import game.obj.crossings.CrossingRule
import game.obj.crossings.DitchJump
import game.obj.crossings.ImportedObjects
import game.obj.crossings.MeiyerditchBoat
import game.obj.crossings.ResourceAreaGate
import game.obj.crossings.WeissBoat
import game.obj.entrances.GwenithBoat
import game.obj.entrances.SacrificialBoat
import game.content.dorgeshKaan.DorgeshKaan
import game.obj.entrances.TarnsLair
import game.content.godWars.GodWarsDungeon
import game.content.mosLeHarmless.MosLeHarmlessCave
import game.bot.scripts.combat.npc.LairTrips
import game.content.revenantCaves.RevenantCaves
import game.content.wildernessLairs.WildernessLair
import game.content.wildernessLairs.WildernessLairs
import game.content.wildernessGodWars.WildernessGodWars
import game.obj.entrances.ScurriusLair
import io.luna.game.model.Position
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.interact.InteractionPolicy
import io.luna.game.model.`object`.GameObject

/**
 * The ways through the imported areas that are not doors, ladders or stairs: every [AreaCrossing], the boats of
 * Meiyerditch, Gwenith and Zul-Andra, the lair of Scurrius, the gate of the Resource Area, the doors and the ladder top
 * of Dorgesh Kaan, the Wilderness Ditch and the ways into and out of the Revenant Caves. Each is one click that takes the bot
 * from one tile to another.
 *
 * @author cbartram
 */
internal object AreaPassageSpec {

    /**
     * One way through, in one direction.
     *
     * @property objectIds The numbers of the objects that are clicked.
     * @property from Where the bot stands to click.
     * @property to Where it ends up.
     * @property option The menu option that leads through, from 1.
     * @property policy How near an object the bot must be.
     * @property requirements What it asks for.
     */
    class Passage(val objectIds: Set<Int>, val from: Position, val to: Position, val option: Int = 1,
                  val policy: InteractionPolicy = InteractionPolicy.STANDARD_SIZE,
                  val requirements: Requirements = Requirements.NONE, val extraTicks: Int = 0,
                  val landings: Set<Position> = setOf(to)) {

        /**
         * Finds the nearest of [objects] that a click from [from] reaches.
         */
        fun target(objects: Collection<GameObject>): GameObject? =
            objects.filter { it.id in objectIds && world.collisionManager.reached(from, it, policy) }
                .minWithOrNull(compareBy({ it.position.computeLongestDistance(from) }, { it.position.x }, { it.position.y }))
    }

    /**
     * The time to click and to be on the way, in ticks, on top of a tick for each tile.
     */
    private const val CLICK_TICKS = 4

    /**
     * What a way with a high fee costs on top, so that bots only take it when they are going to the place behind it.
     */
    private const val FEE_TICKS = 1000

    /**
     * How far apart, in columns, the places are where bots jump the Wilderness Ditch.
     */
    private const val DITCH_SPACING = 8

    /**
     * A column with a tree south of the ditch, whose neighbour bots take.
     */
    private const val BLOCKED_COLUMN = 2987

    /**
     * The columns in which bots jump the Wilderness Ditch. Players jump it anywhere; bots get one place every few tiles,
     * so that the graph stays small and no way has to go far around.
     */
    private val DITCH_COLUMNS = WildernessDitch.RUNS.flatMap { run ->
        (run.first + 1..run.last - 1 step DITCH_SPACING) + (run.last - 1)
    }.map { if (it == BLOCKED_COLUMN) it - 1 else it }.distinct()

    /**
     * The jumps over the ditch, both ways.
     */
    private val ditch: List<Passage> by lazy {
        val long = DITCH_COLUMNS.map { Position(it, WildernessDitch.SOUTH) to Position(it, WildernessDitch.NORTH) }
        val row = WildernessDitch.SIDE_ROWS.first + 1
        val side = Position(WildernessDitch.SIDE_WEST, row) to Position(WildernessDitch.SIDE_EAST, row)
        (long + side).flatMap { (a, b) ->
            listOf(a to b, b to a).map { (from, to) -> Passage(DitchJump.ids, from, to, policy = DitchJump.POLICY) }
        }
    }

    /**
     * What the jutting wall of the Wilderness God Wars Dungeon asks of a bot.
     */
    private val juttingWall = Requirements(skills = mapOf(Skill.AGILITY to WildernessGodWars.AGILITY_LEVEL))

    /**
     * Every way through, in both directions where there is a way back.
     */
    val ALL: List<Passage> by lazy {
        AreaCrossing.values().flatMap { crossing ->
            crossing.lanes.flatMap { lane ->
                listOf(true to (lane.outside to lane.inside), false to (lane.inside to lane.outside))
                    // Ferox Enclave is no shortcut: bots only plan the way out of it.
                    .filterNot { (entering, _) -> entering && crossing == AreaCrossing.FEROX_BARRIERS }
                    .map { (entering, ends) ->
                        Passage(crossing.ids, ends.first, ends.second, crossing.option, crossing.policy,
                                requirements(crossing, entering))
                    }
            }
        } + listOf(
            Passage(setOf(ImportedObjects.number(WeissBoat.BOAT)), WeissBoat.RELLEKKA_LANDING, WeissBoat.WEISS_LANDING,
                    policy = WeissBoat.POLICY),
            Passage(setOf(ImportedObjects.number(WeissBoat.BOAT)), WeissBoat.WEISS_LANDING, WeissBoat.RELLEKKA_LANDING,
                    policy = WeissBoat.POLICY),
            Passage(setOf(MeiyerditchBoat.BURGH_BOAT), MeiyerditchBoat.BURGH_LANDING, MeiyerditchBoat.MEIYERDITCH_LANDING),
            Passage(setOf(17955, 17961).map(ImportedObjects::number).toSet(), MeiyerditchBoat.MEIYERDITCH_LANDING,
                    MeiyerditchBoat.BURGH_LANDING, policy = MeiyerditchBoat.POLICY),
            Passage(ScurriusLair.bars().toSet(), ScurriusLair.OUTSIDE, ScurriusLair.INSIDE),
            Passage(ScurriusLair.water().toSet(), ScurriusLair.INSIDE, ScurriusLair.OUTSIDE, option = 2),
            Passage(GwenithBoat.ids().toSet(), GwenithBoat.VILLAGE, GwenithBoat.MAPLES),
            Passage(GwenithBoat.ids().toSet(), GwenithBoat.MAPLES, GwenithBoat.VILLAGE),
            Passage(setOfNotNull(ImportedObjects.all[MosLeHarmlessCave.ENTRANCE]), MosLeHarmlessCave.OUTSIDE,
                    MosLeHarmlessCave.INSIDE,
                    requirements = Requirements(flags = setOf(AreaPassageCrossing.MOS_CAVE_READY))),
            Passage(MosLeHarmlessCave.exits().toSet(), MosLeHarmlessCave.INSIDE, MosLeHarmlessCave.OUTSIDE),
            Passage(SacrificialBoat.ids().toSet(), SacrificialBoat.PIER, SacrificialBoat.SHRINE,
                    requirements = Requirements(flags = setOf(AreaPassageCrossing.SHRINE_READY))),
            Passage(setOf(ImportedObjects.number(GodWarsDungeon.HOLE)), GodWarsDungeon.OUTSIDE, GodWarsDungeon.INSIDE,
                    requirements = Requirements(flags = setOf(AreaPassageCrossing.GOD_WARS_READY))),
            Passage(setOf(ImportedObjects.number(GodWarsDungeon.ROPE_OUT)), GodWarsDungeon.INSIDE,
                    GodWarsDungeon.OUTSIDE),
            Passage(setOf(ResourceAreaGate.id), ResourceArea.OUTSIDE, ResourceArea.INSIDE,
                    requirements = Requirements(coins = ResourceAreaGate.FEE)),
            Passage(setOf(ResourceAreaGate.id), ResourceArea.INSIDE, ResourceArea.OUTSIDE),
            Passage(setOf(WildernessGodWars.juttingWall()), WildernessGodWars.WALL_NORTH, WildernessGodWars.WALL_SOUTH,
                    requirements = juttingWall),
            Passage(setOf(WildernessGodWars.juttingWall()), WildernessGodWars.WALL_SOUTH, WildernessGodWars.WALL_NORTH,
                    requirements = juttingWall),
            Passage(setOf(6919, 6920), DorgeshKaan.mine, DorgeshKaan.city),
            Passage(setOf(ImportedObjects.number(22945)), DorgeshKaan.city, DorgeshKaan.mine),
            Passage(setOf(ImportedObjects.number(22666)), Position(2720, 5241, 3), DorgeshKaan.cavesBelowLadder)) + ditch +
            RevenantCaves.ENTRANCES.map {
                Passage(setOf(ImportedObjects.number(it.id)), it.from, it.to,
                        requirements = Requirements(flags = setOf(RevenantCaves.ENTRY_FLAG)),
                        extraTicks = FEE_TICKS)
            } + RevenantCaves.EXITS.map { Passage(setOf(ImportedObjects.number(it.id)), it.from, it.to) } + lairs() + TarnsLair.JUMPS.map {
                Passage(setOf(ImportedObjects.number(it.id)), it.from, it.to, option = 5, policy = TarnsLair.POLICY)
            }
    }

    /**
     * The doors of the Wilderness lairs, in and out. Bots have no reason to go into the Escape Caves from the surface.
     */
    private fun lairs(): List<Passage> =
        WildernessLairs.ENTRANCES.filter { it.lair in WildernessLair.BOSS_LAIRS }.map {
            Passage(setOf(ImportedObjects.number(it.id)), it.from, it.to,
                    requirements = Requirements(flags = setOf(LairTrips.entryFlag(it.lair!!))), extraTicks = FEE_TICKS)
        } + WildernessLairs.EXITS.filter { it.lair != null }.map {
            Passage(setOf(ImportedObjects.number(it.id)), it.from, it.to)
        } + WildernessLairs.DEN_EXITS.map {
            Passage(setOf(ImportedObjects.number(it.id)), it.from, WildernessLairs.ESCAPE_POINTS.first(),
                    landings = WildernessLairs.ESCAPE_POINTS.toSet())
        }

    /**
     * The numbers of all objects that lead through.
     */
    val ids: Set<Int> by lazy { ALL.flatMap { it.objectIds }.toSet() }

    /**
     * The crossings whose rule depends on the bot, by the flags of [requirements].
     */
    val rules: Map<String, Pair<AreaCrossing, Boolean>> = AreaCrossing.values()
        .filter { it.rule !== CrossingRule.FREE && it.rule !== CrossingRule.SHANTAY_PASS }
        .flatMap { listOf(flag(it, true) to (it to true), flag(it, false) to (it to false)) }.toMap()

    /**
     * What a bot needs for [crossing]. A Shantay pass counts as the coins that the guard at the gate sells it
     * for, so that a trip takes them along.
     */
    private fun requirements(crossing: AreaCrossing, entering: Boolean): Requirements = when (crossing.rule) {
        CrossingRule.FREE -> Requirements.NONE
        CrossingRule.SHANTAY_PASS -> if (entering) Requirements(coins = CrossingRule.PASS_PRICE) else Requirements.NONE
        else -> Requirements(flags = setOf(flag(crossing, entering)))
    }

    private fun flag(crossing: AreaCrossing, entering: Boolean) =
        "${if (entering) "enter" else "leave"}_${crossing.name.lowercase()}"

    /**
     * Makes a crossing of every way through whose object is among [objects] and whose ends can be stood on. A cache
     * without the areas has none of them.
     */
    fun gather(objects: List<GameObject>, report: GenerationReport,
               canLand: (Position) -> Boolean = LadderDestination::canLand): List<GeneratedObstacle> =
        ALL.mapNotNull { passage ->
            val target = passage.target(objects)
            if (target == null || !canLand(passage.from) || !canLand(passage.to)) {
                report.skipped += "area passage from ${passage.from} to ${passage.to}: no object in reach or no landing"
                null
            } else {
                report.count("area passages")
                val tiles = passage.from.computeLongestDistance(passage.to).coerceAtMost(CLICK_TICKS * 2)
                GeneratedObstacle(EdgeType.CROSSING, target.id, target.position, passage.from, passage.to,
                                  handler = AreaPassageCrossing.ID, bidirectional = false,
                                  cost = CLICK_TICKS + tiles + passage.extraTicks,
                                  requirements = passage.requirements)
            }
        }
}
