package engine.dungeon.entries

import engine.dungeon.Allowed
import engine.dungeon.Check
import engine.dungeon.Dungeon
import engine.dungeon.Shut
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The Shade catacombs below Mort'ton.
 *
 * @author cbartram
 */
object ShadeCatacombs : Dungeon("Shade catacombs") {

    override val areas = listOf(Area.of(3456, 9664, 3519, 9727))

    override val waysIn = listOf(WayIn(Position(3485, 3320), Position(3493, 9725)))

    override val waysOut = listOf(Position(3493, 9726))

    override val shut = listOf(Shut(Position(3507, 9692), "The gold wing needs a gold shade key, which Luna lacks."))

    override val allowed = listOf(
        Allowed(Check.NAMED_TILE, "Sealed pockets, which LoginRescue moves characters out of.",
                Position(3515, 9666), Position(3515, 9667), Position(3515, 9687), Position(3515, 9688),
                Position(3516, 9686), Position(3516, 9687), Position(3517, 9685), Position(3517, 9686)),
        Allowed(Check.NAMED_TILE, "Tiles of the gold wing beside the pockets, where LoginRescue puts characters.",
                Position(3514, 9666), Position(3514, 9667), Position(3514, 9687), Position(3514, 9688),
                Position(3515, 9686), Position(3516, 9685)))
}
