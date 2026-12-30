package api.bot.webwalk.areas

import api.bot.zone.SubZone
import io.luna.game.model.Position

/**
 * The ways from Canifis into the cave of the experiments and the werewolf agility course, and back. The west half of
 * the cave is entered from the mausoleum.
 *
 * @author cbartram
 */
object NewerLookRoutes : AreaRoutes {
    override val routes = emptyMap<Position, List<SubZone>>()

    override val climbs = listOf(Position(3505, 3570) to Position(3504, 9969),
                                 Position(3504, 9969) to Position(3505, 3570),
                                 Position(3578, 3526) to Position(3577, 9927),
                                 Position(3577, 9927) to Position(3578, 3526),
                                 Position(3543, 3463) to Position(3549, 9865),
                                 Position(3549, 9865) to Position(3543, 3463))

    override val tiles = mapOf(Position(3494, 3473) to listOf(Position(3577, 9927), Position(3549, 9865),
                                                              Position(3538, 9873)),
                               Position(3505, 3570) to listOf(Position(3504, 9969)))
}
