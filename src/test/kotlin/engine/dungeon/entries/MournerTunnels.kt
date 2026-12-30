package engine.dungeon.entries

import engine.dungeon.Dungeon
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The tunnels of the mourners below West Ardougne, with the dark beasts, up to the Temple of Light.
 *
 * @author cbartram
 */
object MournerTunnels : Dungeon("Mourner tunnels") {

    override val areas = listOf(Area.of(1856, 4608, 2047, 4671))

    override val waysIn = listOf(WayIn(Position(2542, 3327), Position(2044, 4649)))

    override val waysOut = listOf(Position(2044, 4650))
}
