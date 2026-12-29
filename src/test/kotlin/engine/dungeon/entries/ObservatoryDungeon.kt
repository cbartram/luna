package engine.dungeon.entries

import engine.dungeon.Allowed
import engine.dungeon.Check
import engine.dungeon.Dungeon
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The goblin maze between the goblin house and the Observatory.
 *
 * @author cbartram
 */
object ObservatoryDungeon : Dungeon("Observatory Dungeon") {

    override val areas = listOf(Area.of(2304, 9344, 2367, 9407))

    override val waysIn = listOf(
        WayIn(Position(2458, 3186), Position(2356, 9396)),
        WayIn(Position(2438, 3164), Position(2336, 9352))
    )

    override val waysOut = listOf(Position(2355, 9395), Position(2335, 9351))

    override val allowed = listOf(
        Allowed(Check.HANDLER, "A closed chest and crates of the maze, which hold nothing here",
                Position(2359, 9376), Position(2364, 9396), Position(2365, 9398), Position(2365, 9399),
                Position(2365, 9400))
    )
}
