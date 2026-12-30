package api.bot.webwalk.areas

import api.bot.zone.SubZone
import io.luna.game.model.Position

/**
 * The way from north of the Barbarian Outpost jetty down the whirlpool into the Ancient Cavern.
 *
 * @author cbartram
 */
object AncientCavernRoutes : AreaRoutes {

    override val routes = mapOf(Position(2520, 3570) to listOf(SubZone.ANCIENT_CAVERN))
}
