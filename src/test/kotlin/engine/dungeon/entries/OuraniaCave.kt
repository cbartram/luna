package engine.dungeon.entries

import engine.dungeon.Dungeon
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The Ourania Cave south west of Ardougne.
 *
 * @author cbartram
 */
object OuraniaCave : Dungeon("Ourania Cave") {

    override val areas = listOf(Area.of(3008, 5568, 3071, 5631))

    override val waysIn = listOf(WayIn(Position(2452, 3231), Position(3015, 5629)))

    override val waysOut = listOf(Position(3015, 5630))
}
