package engine.dungeon.entries

import engine.dungeon.Allowed
import engine.dungeon.Check
import engine.dungeon.Dungeon
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The lair of Scurrius at the end of the Varrock Sewers.
 *
 * @author cbartram
 */
object ScurriusLair : Dungeon("lair of Scurrius") {

    override val areas = listOf(Area.of(3290, 9858, 3307, 9877))

    override val waysIn = listOf(WayIn(Position(3289, 9868), Position(3290, 9868)))

    override val waysOut = listOf(Position(3289, 9868))

    override val multiCombat = listOf(Area.of(3290, 9858, 3307, 9877))

    override val allowed = listOf(
        Allowed(Check.NAMED_TILE, Position(3298, 9877),
            "The food that Scurrius looks at, inside of its pile"),
        Allowed(Check.NAMED_TILE, Position(3298, 9858),
            "The food that Scurrius looks at, inside of its pile")
    )
}
