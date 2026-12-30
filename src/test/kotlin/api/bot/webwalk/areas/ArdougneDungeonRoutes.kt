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

    /**
     * The exit ladder of the Witchaven Dungeon, the trapdoor and the ladder of the mourner headquarters, and the door
     * on the way to the gold rocks, which the walking bots open.
     */
    override val climbs = listOf(Position(2696, 9683) to Position(2696, 3283),
                                 Position(2542, 3326) to Position(2044, 4649),
                                 Position(2044, 4649) to Position(2542, 3326),
                                 Position(2727, 9690) to Position(2728, 9690),
                                 Position(2728, 9690) to Position(2727, 9690))

    override val tiles = mapOf(Position(2662, 3306) to listOf(Position(2736, 9690)),
                               Position(2736, 9690) to listOf(Position(2662, 3306)),
                               Position(2542, 3326) to listOf(Position(2028, 4659)),
                               Position(2028, 4659) to listOf(Position(2542, 3326)))
}
