package engine.dungeon.entries

import engine.dungeon.Allowed
import engine.dungeon.Check
import engine.dungeon.Dungeon
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The Kalphite Lair and the Kalphite Queen's chamber below it.
 *
 * @author cbartram
 */
object KalphiteLair : Dungeon("Kalphite Lair") {

    override val areas = listOf(Area.of(3456, 9472, 3519, 9535))

    // The tunnel on the surface and the one down to the queen, both of which take a rope.
    override val waysIn = listOf(
        WayIn(Position(3227, 3108), Position(3484, 9510, 2)),
        WayIn(Position(3509, 9497, 2), Position(3508, 9493))
    )

    override val waysOut = listOf(Position(3483, 9510, 2), Position(3508, 9494))

    override val multiCombat = areas

    override val allowed = listOf(
        Allowed(Check.WAY_IN, "A tunnel entrance has no option until a rope is used on it", Position(3227, 3108),
            Position(3509, 9497, 2))
    )
}
