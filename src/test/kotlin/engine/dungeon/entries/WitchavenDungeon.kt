package engine.dungeon.entries

import engine.dungeon.Dungeon
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The Witchaven Dungeon below the old ruin, with its hellhounds and gold rocks.
 *
 * @author cbartram
 */
object WitchavenDungeon : Dungeon("Witchaven Dungeon") {

    override val areas = listOf(Area.of(2688, 9664, 2751, 9727))

    override val waysIn = listOf(WayIn(Position(2696, 3283), Position(2696, 9683)))

    override val waysOut = listOf(Position(2696, 9682))
}
