package engine.dungeon.entries

import engine.dungeon.Dungeon
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The Abyssal Area north of the Abyss. Its fairy ring is the way in and the way out.
 *
 * @author cbartram
 */
object AbyssalArea : Dungeon("Abyssal Area") {

    override val areas = listOf(Area.of(3008, 4864, 3071, 4927))

    override val waysIn = listOf(WayIn(Position(3059, 4875), Position(3059, 4874)))

    override val waysOut = listOf(Position(3059, 4875))
}
