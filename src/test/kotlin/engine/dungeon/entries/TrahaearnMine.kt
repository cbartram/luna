package engine.dungeon.entries

import engine.dungeon.Dungeon
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The Trahaearn mine below Prifddinas.
 *
 * @author cbartram
 */
object TrahaearnMine : Dungeon("Trahaearn mine") {

    override val areas = listOf(Area.of(2240, 9664, 2303, 9727))

    override val waysIn = listOf(WayIn(Position(2245, 3295), Position(2278, 9702)))

    override val waysOut = listOf(Position(2277, 9703))
}
