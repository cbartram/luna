package engine.dungeon.entries

import engine.dungeon.Dungeon
import engine.dungeon.Passage
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * Mor Ul Rek below the Karamja volcano, with the Fight Caves and Fight Pits beside it.
 *
 * @author cbartram
 */
object MorUlRek : Dungeon("Mor Ul Rek") {

    // The Fight Cave on 37,79 is left out: it is only entered as a copy of its own.
    override val areas = listOf(Area.of(2368, 5120, 2559, 5183), Area.of(2432, 5056, 2559, 5119))

    override val waysIn = listOf(WayIn(Position(2863, 9571), Position(2480, 5174)))

    override val waysOut = listOf(Position(2479, 5176))

    // The hot vent doors to the inner city and into the Fight Pit, in both directions.
    override val passages = listOf(
        Position(2457, 5119) to (Position(2457, 5120) to Position(2457, 5118)),
        Position(2436, 5120) to (Position(2436, 5121) to Position(2436, 5119)),
        Position(2474, 5137) to (Position(2474, 5138) to Position(2474, 5136)),
        Position(2494, 5174) to (Position(2493, 5174) to Position(2495, 5174)),
        Position(2495, 5157) to (Position(2494, 5157) to Position(2496, 5157)),
        Position(2399, 5176) to (Position(2399, 5177) to Position(2399, 5175)),
        Position(2399, 5168) to (Position(2399, 5169) to Position(2399, 5167)))
        .flatMap { (door, ends) ->
            listOf(Passage(door, ends.second, ends.first), Passage(door, ends.first, ends.second))
        }

    override val multiCombat = listOf(Area.of(2375, 5121, 2494, 5182),
                                      Area.of(2432, 5056, 2559, 5120),
                                      Area.of(2495, 5121, 2559, 5183))
}
