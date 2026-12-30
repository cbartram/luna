package engine.dungeon.entries

import engine.dungeon.Dungeon
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The Wilderness Slayer Cave below the east of the Wilderness, entered by two stairs.
 *
 * @author cbartram
 */
object WildernessSlayerCave : Dungeon("Wilderness Slayer Cave") {

    override val areas = listOf(Area.of(3328, 10048, 3455, 10175))

    override val waysIn = listOf(WayIn(Position(3259, 3664), Position(3385, 10052)),
                                 WayIn(Position(3293, 3746), Position(3406, 10145)))

    override val waysOut = listOf(Position(3384, 10050), Position(3405, 10146))

    override val multiCombat = areas

    override val wilderness = areas
}
