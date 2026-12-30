package engine.dungeon.entries

import engine.dungeon.Allowed
import engine.dungeon.Check
import engine.dungeon.Dungeon
import engine.dungeon.Passage
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The Brine Rat Cavern east of Rellekka, with its picture wall and the walkway between its two shores.
 *
 * @author cbartram
 */
object BrineRatCavern : Dungeon("Brine Rat Cavern") {

    override val areas = listOf(Area.of(2688, 10112, 2751, 10175))

    override val waysIn = listOf(WayIn(Position(2748, 3732), Position(2696, 10120)))

    override val waysOut = listOf(Position(2689, 10124), Position(2689, 10125))

    override val passages = listOf(Passage(Position(2707, 10147), Position(2706, 10147), Position(2707, 10147)),
                                   Passage(Position(2707, 10147), Position(2707, 10147), Position(2706, 10147)))

    override val allowed = listOf(
        Allowed(Check.WAY_IN, "a spade breaks through the ground here", Position(2748, 3732)))
}
