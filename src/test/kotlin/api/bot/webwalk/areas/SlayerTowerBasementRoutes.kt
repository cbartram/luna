package api.bot.webwalk.areas

import api.bot.zone.SubZone
import io.luna.game.model.Position

/**
 * The way from Canifis down to the far rooms of the Slayer Tower basement.
 *
 * @author cbartram
 */
object SlayerTowerBasementRoutes : AreaRoutes {
    override val routes = emptyMap<Position, List<SubZone>>()

    override val climbs = listOf(Position(3417, 3536) to Position(3412, 9932, 3),
                                 Position(3412, 9932, 3) to Position(3417, 3536))

    override val tiles = listOf(Position(3494, 3473) to Position(3442, 9970, 3),
                                Position(3494, 3473) to Position(3405, 9968, 3))
}
