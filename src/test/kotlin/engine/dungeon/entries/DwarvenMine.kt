package engine.dungeon.entries

import engine.dungeon.Dungeon
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The Dwarven Mine and the Mining Guild below Falador.
 *
 * @author cbartram
 */
object DwarvenMine : Dungeon("Dwarven Mine") {

    override val areas = listOf(Area.of(2984, 9664, 3071, 9855))

    override val waysIn = listOf(
        // The stairs in Falador, the ladder of the guild and the trapdoor at Ice Mountain.
        WayIn(Position(3058, 3376), Position(3058, 9776)),
        WayIn(Position(3019, 3340), Position(3019, 9741)),
        WayIn(Position(3019, 3450), Position(3019, 9850))
    )

    override val waysOut = listOf(
        Position(3059, 9776),
        Position(3019, 9740),
        Position(3019, 9850)
    )
}
