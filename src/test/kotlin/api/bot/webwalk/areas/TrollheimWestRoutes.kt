package api.bot.webwalk.areas

import api.bot.zone.SubZone
import io.luna.game.model.Position

/**
 * The way from the Trollheim teleport to the mountain trolls west of it.
 *
 * @author cbartram
 */
object TrollheimWestRoutes : AreaRoutes {
    override val routes = mapOf(
        Position(2889, 3677) to listOf(SubZone.TROLLHEIM_MOUNTAIN_TROLLS)
    )
}
