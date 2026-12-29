package engine.dungeon.entries

import engine.dungeon.Allowed
import engine.dungeon.Check
import engine.dungeon.Dungeon
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The mine below Jatizso, with one staircase.
 *
 * @author cbartram
 */
object JatizsoMine : Dungeon("mine of Jatizso") {

    override val areas = listOf(Area.of(2368, 10176, 2431, 10239))

    override val waysIn = listOf(WayIn(Position(2397, 3812), Position(2405, 10188)))

    override val waysOut = listOf(Position(2406, 10188))

    override val allowed = listOf(Allowed(Check.NAMED_TILE, "A corner of the area that asks bots for strength",
                                          Position(2368, 10176)))
}
