package engine.dungeon.entries

import engine.dungeon.Allowed
import engine.dungeon.Check
import engine.dungeon.Dungeon
import engine.dungeon.Passage
import engine.dungeon.Shut
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * Dorgesh Kaan and the caves south of it.
 *
 * @author cbartram
 */
object DorgeshKaanCity : Dungeon("Dorgesh Kaan") {

    override val areas = listOf(Area.of(2688, 5184, 2751, 5375))

    override val waysIn = listOf(WayIn(Position(3317, 9601), Position(2747, 5374)))

    override val waysOut = listOf(Position(2747, 5375))

    override val passages = listOf(Passage(Position(2719, 5241, 3), Position(2715, 5241)))

    override val shut = listOf(Shut(Position(2710, 5206), "the tunnel to the Kalphite Lair"),
                               Shut(Position(2710, 5207), "the tunnel to the Kalphite Lair"))

    override val allowed = listOf(
        Allowed(Check.BLACK_GROUND, "holes that the newer map has in the first floor",
                Position(2725, 5302, 1), Position(2742, 5272, 1), Position(2736, 5266, 1), Position(2711, 5258, 1)),
        Allowed(Check.NPC, "bankers stand behind their booths", Position(2699, 5349), Position(2699, 5348)),
        Allowed(Check.HANDLER, "an item is used on these, and there are no polls", Position(2705, 5354),
                Position(2710, 5273), Position(2735, 5357), Position(2736, 5273), Position(2736, 5276)))
}
