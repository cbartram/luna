package api.bot.webwalk.areas

import api.bot.zone.SubZone
import io.luna.game.model.Position

/**
 * The way from Falador into the Ruins of Camdozaal, to the mines in the west, the forge and the golems in the east.
 *
 * @author cbartram
 */
object CamdozaalRoutes : AreaRoutes {

    override val routes = emptyMap<Position, List<SubZone>>()

    override val tiles = mapOf(Position(2946, 3368) to
                                       listOf(Position(2920, 5812), Position(2953, 5781), Position(3012, 5778)))
}
