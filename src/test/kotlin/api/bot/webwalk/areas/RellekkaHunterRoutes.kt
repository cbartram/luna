package api.bot.webwalk.areas

import api.bot.zone.SubZone
import io.luna.game.model.Position

/**
 * The way from Rellekka past the rock crabs into the Rellekka Hunter area.
 *
 * @author cbartram
 */
object RellekkaHunterRoutes : AreaRoutes {

    override val routes = mapOf(Position(2666, 3657) to listOf(SubZone.RELLEKKA_HUNTER, SubZone.ROCK_CRABS))
}
