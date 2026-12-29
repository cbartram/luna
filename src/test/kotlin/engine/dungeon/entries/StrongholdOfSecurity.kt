package engine.dungeon.entries

import engine.dungeon.Allowed
import engine.dungeon.Check
import engine.dungeon.Dungeon
import engine.dungeon.Passage
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The four floors of the Stronghold of Security. Its doors are walked through, its ladders, ropes, chains and vines
 * climbed by its own scripts, and its portals lead to the reward of a floor.
 *
 * @author cbartram
 */
object StrongholdOfSecurity : Dungeon("Stronghold of Security") {

    override val areas = listOf(Area.of(1856, 5184, 1919, 5247), Area.of(1984, 5184, 2047, 5247),
                                Area.of(2112, 5248, 2175, 5311), Area.of(2304, 5184, 2367, 5247))

    override val waysIn = listOf(WayIn(Position(3081, 3420), Position(1859, 5243)))

    override val waysOut = listOf(Position(1859, 5244), Position(1913, 5226), Position(1881, 5232),
                                  Position(2011, 5192), Position(2017, 5210), Position(2031, 5189),
                                  Position(2040, 5208), Position(2309, 5240), Position(2350, 5215))

    override val passages = listOf(
        Passage(Position(1902, 5222), Position(2042, 5245)),
        Passage(Position(2042, 5246), Position(1859, 5243)),
        Passage(Position(2026, 5218), Position(2123, 5252)),
        Passage(Position(2123, 5251), Position(2042, 5245)),
        Passage(Position(2150, 5278), Position(2123, 5252)),
        Passage(Position(2148, 5284), Position(2358, 5215)),
        Passage(Position(2358, 5216), Position(2123, 5252)),
        Passage(Position(1863, 5238), Position(1906, 5222)),
        Passage(Position(2039, 5240), Position(2020, 5215)),
        Passage(Position(2120, 5258), Position(2143, 5280)),
        Passage(Position(2365, 5212), Position(2343, 5214)))

    override val multiCombat = listOf(Area.of(1856, 5184, 1919, 5247))

    override val allowed = listOf(
        Allowed(Check.PASSAGE, listOf(tile(1859, 5244), tile(1902, 5222), tile(2042, 5246), tile(1913, 5226),
                                      tile(2026, 5218)),
                "these ladders are climbed by the scripts of the Stronghold, not as ladders.kts does"))

    private fun tile(x: Int, y: Int) = Area.of(x, y, x, y)
}
