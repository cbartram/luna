package api.bot.webwalk.areas

import api.bot.zone.SubZone
import game.obj.entrances.Entrance
import io.luna.game.model.Position

/**
 * The way from the Wilderness through the cave and past the jutting wall of the Wilderness God Wars Dungeon to the
 * armies, and back.
 *
 * @author cbartram
 */
object WildernessGodWarsRoutes : AreaRoutes {

    override val entrances = setOf(Entrance.WILDERNESS_GOD_WARS_IN, Entrance.WILDERNESS_GOD_WARS_OUT,
                                   Entrance.WILDERNESS_GOD_WARS_SOUTH_DOWN, Entrance.WILDERNESS_GOD_WARS_SOUTH_UP)

    override val routes = emptyMap<Position, List<SubZone>>()

    override val tiles = mapOf(Position(3017, 3745) to listOf(Position(3040, 10140)))
}
