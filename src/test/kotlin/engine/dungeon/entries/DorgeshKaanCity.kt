package engine.dungeon.entries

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
}
