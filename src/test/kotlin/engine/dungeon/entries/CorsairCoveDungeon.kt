package engine.dungeon.entries

import engine.dungeon.Dungeon
import engine.dungeon.Passage
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The Corsair Cove Dungeon, whose western part is the basement of the Myths' Guild.
 *
 * @author cbartram
 */
object CorsairCoveDungeon : Dungeon("Corsair Cove Dungeon") {

    override val areas = listOf(Area.of(1856, 8960, 2111, 9023), Area.of(1856, 9024, 1983, 9087))

    override val waysIn = listOf(WayIn(Position(2523, 2861), Position(2012, 9004)),
                                 WayIn(Position(2482, 2890), Position(1971, 9035)),
                                 WayIn(Position(2456, 2846), Position(1936, 9009)),
                                 WayIn(Position(2444, 2819), Position(1939, 8968)))

    override val waysOut = listOf(Position(2012, 9005), Position(1970, 9033), Position(1937, 9009),
                                  Position(1938, 8966))

    override val passages = listOf(Passage(Position(1968, 8986), Position(1969, 8986), Position(1967, 8986)),
                                   Passage(Position(1968, 8986), Position(1967, 8986), Position(1969, 8986)),
                                   Passage(Position(1981, 8996), Position(1981, 8999), Position(1981, 8994)),
                                   Passage(Position(1981, 8996), Position(1981, 8994), Position(1981, 8999)))
}
