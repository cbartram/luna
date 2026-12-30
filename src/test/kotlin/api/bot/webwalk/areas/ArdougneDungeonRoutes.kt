package api.bot.webwalk.areas

import api.bot.zone.SubZone
import io.luna.game.model.Position

/**
 * The ways into the hellhound cave of the Witchaven Dungeon and to the dark beasts below the Temple of Light, and
 * back out.
 *
 * @author cbartram
 */
object ArdougneDungeonRoutes : AreaRoutes {

    override val routes = emptyMap<Position, List<SubZone>>()

    override val tiles = mapOf(Position(2662, 3306) to listOf(Position(2736, 9690)),
                               Position(2736, 9690) to listOf(Position(2662, 3306)),
                               Position(2541, 3325) to listOf(Position(2028, 4659)),
                               Position(2028, 4659) to listOf(Position(2541, 3325)))
}
