package api.bot.webwalk.areas

import api.bot.zone.SubZone
import api.bot.zone.Zone
import game.obj.entrances.Entrance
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
     * Single tiles that are walked to from a start and back, for places that no bot works at.
     */
    val tiles: Map<Position, List<Position>>
        get() = emptyMap()

    /**
     * The ways of [Entrance] that the walks take, such as a cave into a dungeon.
     */
    val entrances: Set<Entrance>
        get() = emptySet()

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
