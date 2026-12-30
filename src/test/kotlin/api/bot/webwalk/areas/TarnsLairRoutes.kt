package api.bot.webwalk.areas

import api.bot.zone.SubZone
import io.luna.game.model.Position

/**
 * The way from the cart tunnels of the Abandoned Mine through Tarn's Lair to the banker and to the hall before Tarn's
 * room, and back.
 *
 * @author cbartram
 */
object TarnsLairRoutes : AreaRoutes {

    override val routes = emptyMap<Position, List<SubZone>>()

    override val tiles = mapOf(Position(3441, 3232) to listOf(Position(3193, 4569), Position(3149, 4648)))
}
