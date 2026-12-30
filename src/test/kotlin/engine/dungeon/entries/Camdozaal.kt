package engine.dungeon.entries

import engine.dungeon.Allowed
import engine.dungeon.Check
import engine.dungeon.Dungeon
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The Ruins of Camdozaal below Ice Mountain. The cave of the lake boss, north of the fishing lake, has no way into it yet.
 *
 * @author cbartram
 */
object Camdozaal : Dungeon("Ruins of Camdozaal") {

    override val areas = listOf(Area.of(2880, 5760, 3071, 5823), Area.of(2880, 5824, 2943, 5887))

    override val waysIn = listOf(WayIn(Position(2999, 3493), Position(2952, 5762)))

    override val waysOut = listOf(Position(2951, 5761))

    override val allowed = listOf(
        Allowed(Check.NPC, Position(2948, 5817), "A spider that nobody can attack lives in a nook behind the rocks."),
        Allowed(Check.HANDLER, "A bar is used on an anvil, the option itself does nothing on any anvil of Luna.",
                Position(2955, 5802), Position(2960, 5803)))
}
