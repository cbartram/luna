package engine.dungeon.entries

import engine.dungeon.Dungeon
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The Iorwerth Dungeon below Prifddinas.
 *
 * @author cbartram
 */
object IorwerthDungeon : Dungeon("Iorwerth Dungeon") {

    override val areas = listOf(Area.of(2112, 9600, 2239, 9727))

    override val waysIn = listOf(WayIn(Position(2200, 3291), Position(2201, 9693)))

    override val waysOut = listOf(Position(2200, 9694))
}
