package api.bot.webwalk.areas

import api.bot.zone.SubZone
import io.luna.game.model.Position

/**
 * The way from Draynor Manor down to the sourhogs and back, and the way through the Brine Rat Cavern from where a spade
 * lands to its far shore and out to the hill east of Rellekka.
 *
 * @author cbartram
 */
object SourhogBrineRoutes : AreaRoutes {
    override val routes = emptyMap<Position, List<SubZone>>()

    override val climbs = listOf(Position(2748, 3732) to Position(2696, 10120))

    override val tiles = mapOf(Position(3150, 3349) to listOf(Position(3165, 9678)),
                               Position(2729, 3734) to listOf(Position(2702, 10135), Position(2742, 10154)))
}
