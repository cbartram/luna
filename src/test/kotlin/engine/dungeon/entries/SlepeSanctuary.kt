package engine.dungeon.entries

import engine.dungeon.Allowed
import engine.dungeon.Check
import engine.dungeon.Dungeon
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The Sisterhood Sanctuary below Slepe, its cellar, and the arena of the Nightmare.
 *
 * @author cbartram
 */
object SlepeSanctuary : Dungeon("Sisterhood Sanctuary") {

    override val areas = listOf(Area.of(3712, 9664, 3903, 9983))

    override val waysIn = listOf(
        WayIn(Position(3727, 3300), Position(3738, 9703, 1)),
        // The trapdoor of the cellar west of the church.
        WayIn(Position(3719, 3307), Position(3732, 9683))
    )

    override val waysOut = listOf(
        Position(3738, 9700, 1),
        Position(3733, 9683)
    )

    override val multiCombat = listOf(Area.of(3840, 9920, 3903, 9983))

    override val allowed = listOf(
        Allowed(Check.NPC,
            "The Nightmare asleep in the pool, which nobody walks on",
            Position(3806, 9757)),
        Allowed(Check.NPC,
            "The totems on their stands at the corners of the arena",
            Position(3863, 9942), Position(3863, 9958), Position(3879, 9942), Position(3879, 9958))
    )
}
