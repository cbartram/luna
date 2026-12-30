package engine.dungeon.entries

import engine.dungeon.Dungeon
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The cave of the experiments below Fenkenstrain's castle, entered through two memorials.
 *
 * @author cbartram
 */
object ExperimentCave : Dungeon("Experiment cave") {

    override val areas = listOf(Area.of(3456, 9920, 3583, 9983))

    override val waysIn = listOf(WayIn(Position(3505, 3571), Position(3504, 9969)),
                                 WayIn(Position(3578, 3527), Position(3577, 9927)))

    override val waysOut = listOf(Position(3504, 9970), Position(3578, 9927))
}
