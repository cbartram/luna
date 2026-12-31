package api.bot.webwalk.areas

import api.bot.zone.SubZone
import io.luna.game.model.Position

/**
 * The way from the entrance of the Iorwerth Dungeon to both groups of dark beasts, and through the dark beasts of the
 * Mourner Tunnels.
 *
 * @author cbartram
 */
object IorwerthDungeonRoutes : AreaRoutes {

    override val routes = mapOf(Position(2201, 9693) to listOf(SubZone.IORWERTH_DARK_BEASTS_SOUTH,
                                                               SubZone.IORWERTH_DARK_BEASTS_WEST),
                                Position(2044, 4649) to listOf(SubZone.DARK_BEAST_CAVE_EAST, SubZone.DARK_BEAST_CAVE))
}
