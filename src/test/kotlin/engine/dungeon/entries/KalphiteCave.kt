package engine.dungeon.entries

import engine.dungeon.Dungeon
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The Kalphite Cave south east of the Shantay Pass. The River Elid cave shares its eastern square and is left out.
 *
 * @author cbartram
 */
object KalphiteCave : Dungeon("Kalphite Cave") {

    override val areas = listOf(Area.of(3264, 9472, 3343, 9551))

    override val waysIn = listOf(WayIn(Position(3319, 3121), Position(3305, 9497)))

    override val waysOut = listOf(Position(3306, 9497))

    override val multiCombat = areas
}
