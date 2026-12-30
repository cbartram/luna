package engine.dungeon.entries

import engine.dungeon.Dungeon
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The basement of the Slayer Tower, on floor 3.
 *
 * @author cbartram
 */
object SlayerTowerBasement : Dungeon("Slayer Tower basement") {

    override val areas = listOf(Area.of(3392, 9920, 3455, 9983))

    override val waysIn = listOf(WayIn(Position(3417, 3535), Position(3412, 9932, 3)))

    override val waysOut = listOf(Position(3412, 9931, 3))
}
