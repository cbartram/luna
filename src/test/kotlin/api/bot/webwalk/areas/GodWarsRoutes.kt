package api.bot.webwalk.areas

import api.bot.zone.SubZone
import io.luna.game.model.Position

/**
 * The way from below Trollheim through the hole of the God Wars Dungeon to the middle of its main hall, and back.
 *
 * @author cbartram
 */
object GodWarsRoutes : AreaRoutes {

    override val routes = emptyMap<Position, List<SubZone>>()

    override val tiles = mapOf(Position(2899, 3713) to listOf(Position(2882, 5311, 2)))
}
