package engine.dungeon.entries

import engine.dungeon.Dungeon
import engine.dungeon.Passage
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area
import game.content.wildernessLairs.WildernessLairs as Lairs

/**
 * The lairs of the Wilderness bosses and the Escape Caves. A lair without its boss only lets staff through.
 *
 * @author cbartram
 */
object WildernessBossLairs : Dungeon("Wilderness boss lairs") {

    private val scorpia = Area.of(3200, 10304, 3263, 10367)
    private val vetion = Area.of(3264, 10176, 3327, 10239)
    private val escapeAndCallisto = Area.of(3328, 10240, 3391, 10367)
    private val silkChasm = Area.of(3392, 10176, 3455, 10239)
    private val webChasm = Area.of(1600, 11520, 1663, 11583)
    private val huntersEnd = Area.of(1728, 11520, 1791, 11583)
    private val skeletalTomb = Area.of(1856, 11520, 1919, 11583)
    private val corporealBeast = Area.of(2944, 4352, 3007, 4415)

    override val areas = listOf(scorpia, vetion, escapeAndCallisto, silkChasm, webChasm, huntersEnd, skeletalTomb,
                                corporealBeast)

    override val waysIn = Lairs.ENTRANCES.map { WayIn(it.obj, it.to) }

    override val waysOut = Lairs.EXITS.map { it.obj }

    override val passages = Lairs.DEN_EXITS.flatMap { (_, at) -> Lairs.ESCAPE_POINTS.map { Passage(at, it) } } +
            listOf(Passage(Position(2971, 4382, 2), Lairs.PASSAGE_EAST, Lairs.PASSAGE_WEST),
                   Passage(Position(2971, 4382, 2), Lairs.PASSAGE_WEST, Lairs.PASSAGE_EAST))

    override val multiCombat = listOf(scorpia, vetion, escapeAndCallisto, silkChasm, corporealBeast)

    override val wilderness = areas - corporealBeast
}
