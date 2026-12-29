package engine.dungeon.entries

import engine.dungeon.Dungeon
import engine.dungeon.Passage
import engine.dungeon.Shut
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The Asgarnian Ice Dungeon.
 *
 * @author cbartram
 */
object AsgarnianIceDungeon : Dungeon("Asgarnian Ice Dungeon") {

    override val areas = listOf(Area.of(2880, 9536, 3092, 9599))

    override val waysIn = listOf(WayIn(Position(3008, 3150), Position(3007, 9549)))

    override val waysOut = listOf(Position(3008, 9550, 1))

    // The icy steps between the wyverns and their upper area.
    override val passages = listOf(
        Passage(Position(3060, 9556, 1), Position(3060, 9557), Position(3060, 9555)),
        Passage(Position(3060, 9556, 1), Position(3060, 9555), Position(3060, 9557))
    )

    override val shut = listOf(Shut(Position(2948, 9573), "Luna lacks the fight against the Royal Titans."))

    override val multiCombat = listOf(Area.of(2944, 9536, 2980, 9599))
}
