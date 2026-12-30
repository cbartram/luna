package api.bot.webwalk.areas

import api.bot.zone.SubZone
import api.bot.zone.Zone
import io.luna.game.model.Position

/**
 * What [api.bot.webwalk.NewAreaRoutes] checks for one map area. Every object in this package that implements it is
 * checked, so each area has a file of its own here.
 *
 * @author cbartram
 */
interface AreaRoutes {

    /**
     * Where the walks start on the 377 map, with the places that they lead to on foot.
     */
    val routes: Map<Position, List<SubZone>>

    /**
     * Ladders that the walks to [tiles] climb, as the tile they are used from and the tile they lead to.
     */
    val climbs: List<Pair<Position, Position>>
        get() = emptyList()

    /**
     * Walks to tiles that no zone holds, such as a dungeon that bots do no work in. Each pair is a start and a tile that
     * a bot reaches from there on foot and gets back from.
     */
    val tiles: List<Pair<Position, Position>>
        get() = emptyList()

    /**
     * What bots work at in the places of [routes], and how many of it a bot has to be able to reach.
     */
    val work: Map<SubZone, Pair<Set<Int>, Int>>
        get() = emptyMap()

    /**
     * Zones whose anchor has to be in reach of one of the starts.
     */
    val anchors: List<Zone>
        get() = emptyList()
}
