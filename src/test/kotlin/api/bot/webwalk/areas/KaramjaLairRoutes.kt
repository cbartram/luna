package api.bot.webwalk.areas

import api.bot.zone.SubZone
import io.luna.game.model.Position

/**
 * The way through the Karamja volcano into Elvarg's lair and out to Crandor.
 *
 * @author cbartram
 */
object KaramjaLairRoutes : AreaRoutes {
    override val routes = emptyMap<Position, List<SubZone>>()

    override val climbs = listOf(Position(2856, 3167) to Position(2856, 9570),
                                 Position(2856, 9570) to Position(2856, 3167),
                                 Position(2833, 3256) to Position(2833, 9656),
                                 Position(2833, 9656) to Position(2833, 3256))

    // The secret wall between the volcano and the lair is not walked by the route graph, so each side has its start.
    override val tiles = mapOf(Position(2856, 3167) to listOf(Position(2836, 9595)),
                               Position(2833, 3256) to listOf(Position(2850, 9636), Position(2834, 9656)))
}
