package api.bot.webwalk.areas

import api.bot.zone.SubZone
import io.luna.game.model.Position

/**
 * The way from the Barbarian Outpost down the whirlpool into the Ancient Cavern.
 *
 * @author cbartram
 */
object AncientCavernRoutes : AreaRoutes {

    override val routes = mapOf(Position(2535, 3550) to listOf(SubZone.ANCIENT_CAVERN))
}
