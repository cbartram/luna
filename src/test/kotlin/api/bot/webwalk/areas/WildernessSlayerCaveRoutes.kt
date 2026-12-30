package api.bot.webwalk.areas

import api.bot.zone.SubZone
import io.luna.game.model.Position

/**
 * The way through the Wilderness Slayer Cave, down the stairs of one entrance to the far end and back.
 *
 * @author cbartram
 */
object WildernessSlayerCaveRoutes : AreaRoutes {

    override val routes = emptyMap<Position, List<SubZone>>()

    override val tiles = mapOf(Position(3259, 3663) to listOf(Position(3406, 10145)),
                               Position(3293, 3749) to listOf(Position(3385, 10052)))
}
