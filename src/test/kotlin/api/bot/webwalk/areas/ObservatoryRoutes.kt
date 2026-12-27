package api.bot.webwalk.areas

import api.bot.zone.SubZone
import io.luna.game.model.Position

/**
 * The fruit tree patch of the Observatory's square, reached from the north.
 *
 * @author cbartram
 */
object ObservatoryRoutes : AreaRoutes {

    override val routes = mapOf(Position(2470, 3210) to listOf(SubZone.GNOME_VILLAGE_FRUIT_PATCH))
}
