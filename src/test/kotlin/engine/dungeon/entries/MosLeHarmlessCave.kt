package engine.dungeon.entries

import engine.dungeon.Allowed
import engine.dungeon.Check
import engine.dungeon.Dungeon
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The cave of Mos Le'Harmless, and the two small islands that its staircases lead up to.
 *
 * @author cbartram
 */
object MosLeHarmlessCave : Dungeon("cave of Mos Le'Harmless") {

    override val areas = listOf(Area.of(3712, 9344, 3775, 9471), Area.of(3776, 9408, 3839, 9471),
                                Area.of(3806, 3053, 3819, 3069), Area.of(3822, 3052, 3837, 3069))

    override val waysIn = listOf(WayIn(Position(3748, 2973), Position(3748, 9373)))

    override val waysOut = listOf(Position(3749, 9373), Position(3749, 9374))

    override val allowed = listOf(Allowed(Check.NAMED_TILE, Position(3810, 3055), "a stepping stone in the water"))
}
