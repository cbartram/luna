package api.bot.webwalk.areas

import api.bot.zone.SubZone
import io.luna.game.model.Position

/**
 * The way from the woods south of Piscatoris through the cave into the Kraken Cove, and to its waterfiends.
 *
 * @author cbartram
 */
object KrakenCoveRoutes : AreaRoutes {

    override val climbs = listOf(Position(2278, 3610) to Position(2276, 9988),
                                 Position(2276, 9988) to Position(2278, 3610))

    override val routes = mapOf(Position(2358, 3640) to listOf(
        SubZone.KRAKEN_COVE, SubZone.KRAKEN_COVE_WATERFIENDS_WEST, SubZone.KRAKEN_COVE_WATERFIENDS_EAST))
}
