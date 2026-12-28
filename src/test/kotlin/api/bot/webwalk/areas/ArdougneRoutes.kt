package api.bot.webwalk.areas

import api.bot.zone.SubZone
import io.luna.game.model.Position

/**
 * The ways into the parts of East Ardougne that come from the newer map, and past them.
 *
 * @author cbartram
 */
object ArdougneRoutes : AreaRoutes {

    override val routes = mapOf(
        // From the Combat Training Camp's side and from the north of the city.
        Position(2606, 3222) to listOf(SubZone.ARDOUGNE_MARKETPLACE, SubZone.SOUTH_ARDOUGNE_WILLOWS,
                                       SubZone.ARDOUGNE_WARRIOR_THIEVING),
        Position(2662, 3343) to listOf(SubZone.ARDOUGNE_MARKETPLACE, SubZone.ARDOUGNE_SQUARE_THIEVING,
                                       SubZone.ARDOUGNE_SOUTH_RANGE, SubZone.ARDOUGNE_SOUTH_FIREMAKING))
}
