package api.bot.webwalk.areas

import api.bot.zone.SubZone
import io.luna.game.model.Position

/**
 * The way from Canifis to the feral vampires of the Haunted Woods.
 *
 * @author cbartram
 */
object SlayerCampRoutes : AreaRoutes {
    override val routes = mapOf(Position(3494, 3473) to listOf(SubZone.HAUNTED_WOODS_VAMPIRES))
}
