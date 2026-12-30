package api.bot.webwalk.areas

import api.bot.zone.SubZone
import io.luna.game.model.Position

/**
 * The ways from Mort'ton through the doors of the Shade catacombs into each kind of room, and out again.
 *
 * @author cbartram
 */
object ShadeCatacombsRoutes : AreaRoutes {

    override val routes = emptyMap<Position, List<SubZone>>()

    override val tiles = mapOf(Position(3485, 3322) to listOf(
        // The entrance hall, the two ends of the Phrin shadows, the Riyl, Asyn and Fiyr rooms.
        Position(3493, 9725), Position(3478, 9721), Position(3508, 9725), Position(3478, 9706),
        Position(3461, 9669), Position(3465, 9706),
        // The black rooms of the east side, and the silver rooms.
        Position(3486, 9685), Position(3461, 9696)))
}
