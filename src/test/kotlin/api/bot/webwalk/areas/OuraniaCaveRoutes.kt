package api.bot.webwalk.areas

import api.bot.zone.SubZone
import io.luna.game.model.Position

/**
 * The way from the surface south west of Ardougne down to the altar of the Ourania Cave.
 *
 * @author cbartram
 */
object OuraniaCaveRoutes : AreaRoutes {
    override val routes = emptyMap<Position, List<SubZone>>()

    override val climbs = listOf(Position(2452, 3232) to Position(3015, 5629),
                                 Position(3015, 5629) to Position(2452, 3232))

    override val tiles = mapOf(Position(2466, 3222) to listOf(Position(3014, 5625), Position(3059, 5577)))
}
