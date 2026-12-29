package engine.dungeon.entries

import engine.dungeon.Dungeon
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The Stronghold Slayer Cave. Brimstail's cave shares a square with it and is left out.
 *
 * @author cbartram
 */
object StrongholdSlayerCave : Dungeon("Stronghold Slayer Cave") {

    override val areas = listOf(
        Area.of(2368, 9728, 2495, 9791),
        Area.of(2400, 9792, 2495, 9807),
        Area.of(2421, 9808, 2495, 9855)
    )

    override val waysIn = listOf(WayIn(Position(2428, 3423), Position(2429, 9824)))

    override val waysOut = listOf(
        Position(2430, 9824),
        Position(2430, 9825)
    )
}
