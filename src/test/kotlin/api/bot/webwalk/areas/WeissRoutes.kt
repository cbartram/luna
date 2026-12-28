package api.bot.webwalk.areas

import api.bot.zone.SubZone
import io.luna.game.model.Position

/**
 * The way from Rellekka by Larry's boat and up the cliff into Weiss.
 *
 * @author cbartram
 */
object WeissRoutes : AreaRoutes {

    override val routes = mapOf(Position(2666, 3657) to listOf(SubZone.WEISS))
}
