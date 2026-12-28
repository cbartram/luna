package engine.dungeon.entries

import engine.dungeon.Dungeon
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The lobby of the Gauntlet, which itself is not open.
 *
 * @author cbartram
 */
object GauntletLobby : Dungeon("lobby of the Gauntlet") {

    override val areas = listOf(Area.of(3008, 6112, 3071, 6143))

    override val waysIn = listOf(WayIn(Position(2205, 3362), Position(3032, 6125, 1)))

    override val waysOut = listOf(Position(3032, 6124, 1))
}
