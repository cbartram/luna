package engine.dungeon.entries

import engine.dungeon.Dungeon
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The prison of Zalcano.
 *
 * @author cbartram
 */
object ZalcanoPrison : Dungeon("prison of Zalcano") {

    override val areas = listOf(Area.of(3008, 6016, 3071, 6095))

    override val waysIn = listOf(WayIn(Position(2257, 3306), Position(3033, 6068)))

    override val waysOut = listOf(Position(3033, 6069))

    override val multiCombat = listOf(Area.of(3022, 6037, 3045, 6061))
}
