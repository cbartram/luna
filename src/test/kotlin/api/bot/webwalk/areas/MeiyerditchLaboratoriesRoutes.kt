package api.bot.webwalk.areas

import api.bot.zone.SubZone
import io.luna.game.model.Position

/**
 * The ways from Meiyerditch and Darkmeyer down to the laboratories, and into the Morytania spider cave.
 *
 * @author cbartram
 */
object MeiyerditchLaboratoriesRoutes : AreaRoutes {

    override val routes = emptyMap<Position, List<SubZone>>()

    override val climbs = listOf(Position(3593, 3272) to Position(3593, 9674),
                                 Position(3593, 9674) to Position(3593, 3272),
                                 Position(3643, 3306) to Position(3637, 9695),
                                 Position(3637, 9695) to Position(3643, 3306))

    override val tiles = mapOf(
        Position(3593, 3272) to listOf(Position(3596, 9682)),
        Position(3643, 3306) to listOf(Position(3593, 9740), Position(3567, 9737), Position(3616, 9751),
                                       Position(3560, 9809)),
        Position(3657, 3407) to listOf(Position(3668, 9820), Position(3698, 9840), Position(3697, 9817),
                                       Position(3678, 9853)))
}
