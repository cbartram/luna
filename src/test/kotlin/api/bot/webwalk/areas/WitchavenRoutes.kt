package api.bot.webwalk.areas

import api.bot.zone.SubZone
import io.luna.game.model.Position

/**
 * The ways from Ardougne into Witchaven.
 *
 * @author cbartram
 */
object WitchavenRoutes : AreaRoutes {

    override val routes = mapOf(Position(2662, 3306) to listOf(SubZone.WITCHAVEN, SubZone.EAST_ARDOUGNE_WILLOWS))
}
