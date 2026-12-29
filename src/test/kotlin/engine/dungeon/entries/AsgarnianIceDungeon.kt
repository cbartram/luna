package engine.dungeon.entries

import engine.dungeon.Allowed
import engine.dungeon.Check
import engine.dungeon.Dungeon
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

    override val waysOut = listOf(Position(3008, 9550))

    override val shut = listOf(Shut(Position(2948, 9573), "Luna lacks the fight against the Royal Titans."))

    override val multiCombat = listOf(Area.of(2944, 9536, 2980, 9599))

    override val allowed = listOf(
        Allowed(Check.HANDLER, "The chests of the pirates have no script, as their crates on the 377 map have none",
                Position(2986, 9583), Position(2987, 9584), Position(2988, 9585))
    )
}
