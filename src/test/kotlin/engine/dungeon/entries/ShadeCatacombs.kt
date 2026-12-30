package engine.dungeon.entries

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
}
