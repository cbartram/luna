package engine.dungeon.entries

import engine.dungeon.Allowed
import engine.dungeon.Check
import engine.dungeon.Dungeon
import engine.dungeon.Passage
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The cave of the ice trolls between Neitiznot and Jatizso. The western mouth leads to the ladder in the east, and the
 * openings in the north lead out only.
 *
 * @author cbartram
 */
object IceTrollCave : Dungeon("cave of the ice trolls") {

    override val areas = listOf(Area.of(2368, 10240, 2431, 10303))

    override val waysIn = listOf(WayIn(Position(2316, 3894), Position(2420, 10279, 1)))

    override val waysOut = listOf(Position(2421, 10279, 1), Position(2393, 10301, 1), Position(2394, 10301, 1),
                                  Position(2395, 10301, 1))

    override val passages = listOf(Passage(Position(2397, 10258, 1), Position(2393, 10258, 1)),
                                   Passage(Position(2394, 10258, 1), Position(2398, 10258, 1)),
                                   Passage(Position(2385, 10260, 1), Position(2385, 10264, 1)),
                                   Passage(Position(2385, 10263, 1), Position(2385, 10259, 1)))

    override val multiCombat = listOf(Area.of(2368, 10240, 2431, 10303, 1))

    override val allowed = listOf(Allowed(Check.NAMED_TILE, "A corner of the area that asks bots for strength",
                                          Position(2431, 10303)))
}
