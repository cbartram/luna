package engine.dungeon.entries

import engine.dungeon.Dungeon
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The Ruins of Camdozaal below Ice Mountain. The lake boss has no way to it yet.
 *
 * @author cbartram
 */
object Camdozaal : Dungeon("Ruins of Camdozaal") {

    override val areas = listOf(Area.of(2880, 5760, 3071, 5823), Area.of(2880, 5824, 2943, 5887))

    override val waysIn = listOf(WayIn(Position(2999, 3493), Position(2952, 5762)))

    override val waysOut = listOf(Position(2951, 5761))
}
