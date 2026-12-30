package engine.dungeon.entries

import engine.dungeon.Allowed
import engine.dungeon.Check
import engine.dungeon.Dungeon
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The Deep Wilderness Dungeon, entered by one stair, with a crevice between the stairs and the fire giants.
 *
 * @author cbartram
 */
object DeepWildernessDungeon : Dungeon("Deep Wilderness Dungeon") {

    override val areas = listOf(Area.of(3008, 10304, 3071, 10367))

    override val waysIn = listOf(WayIn(Position(3044, 3924), Position(3045, 10323)))

    override val waysOut = listOf(Position(3044, 10324))

    override val wilderness = areas

    override val allowed = listOf(Allowed(Check.ITEM, Position(3018, 10353),
                                          "The wine stands on a table and is taken with Telekinetic Grab."))
}
