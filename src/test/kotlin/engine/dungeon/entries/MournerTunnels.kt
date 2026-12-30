package engine.dungeon.entries

import engine.dungeon.Allowed
import engine.dungeon.Check
import engine.dungeon.Dungeon
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The tunnels of the mourners below West Ardougne, with the dark beasts. The square of the Temple of Light west of it
 * has the floor plan of the 377 map and belongs to quests that Luna lacks, so it is left out.
 *
 * @author cbartram
 */
object MournerTunnels : Dungeon("Mourner tunnels") {

    override val areas = listOf(Area.of(1984, 4608, 2047, 4671))

    override val waysIn = listOf(WayIn(Position(2542, 3327), Position(2044, 4649)))

    override val waysOut = listOf(Position(2044, 4650))

    override val allowed = listOf(
        Allowed(Check.EDGE, "The tunnel west to the Temple of Light", Position(1983, 4624), Position(1983, 4625),
            Position(1983, 4626), Position(1983, 4627), Position(1983, 4628)),
        Allowed(Check.HANDLER, "A desk and a closed chest of the mourners, scenery of the 377 map without a script",
            Position(2043, 4629), Position(2039, 4633))
    )
}
