package api.bot.webwalk.areas

import api.bot.zone.SubZone
import io.luna.game.model.Position

/**
 * The Deep Wilderness Dungeon, down its stairs to the giants and on to the monks of the north passage.
 *
 * @author cbartram
 */
object DeepWildernessDungeonRoutes : AreaRoutes {
    private val above = Position(3045, 3927)
    private val below = Position(3045, 10323)

    override val routes = mapOf(
        Position(3094, 3493) to listOf(SubZone.DEEP_WILDERNESS_DUNGEON_HILL_GIANTS,
                                       SubZone.DEEP_WILDERNESS_DUNGEON_FIRE_GIANTS))

    override val climbs = listOf(above to below, below to above)

    override val tiles = mapOf(above to listOf(Position(3020, 10354), Position(3060, 10334)))
}
