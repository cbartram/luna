package api.bot.webwalk.areas

import api.bot.zone.SubZone
import io.luna.game.model.Position

/**
 * The way from Burthorpe to the entrance of the Warriors' Guild.
 *
 * @author cbartram
 */
object WarriorsGuildRoutes : AreaRoutes {

    override val routes = mapOf(Position(2899, 3545) to listOf(SubZone.WARRIORS_GUILD))
}
