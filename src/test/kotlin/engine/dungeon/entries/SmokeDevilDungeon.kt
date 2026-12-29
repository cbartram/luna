package engine.dungeon.entries

import engine.dungeon.Dungeon
import engine.dungeon.Shut
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The Smoke Devil Dungeon south of Castle Wars, with the closed room of the thermonuclear smoke devil.
 *
 * @author cbartram
 */
object SmokeDevilDungeon : Dungeon("Smoke Devil Dungeon") {

    override val areas = listOf(Area.of(2304, 9408, 2431, 9471))

    override val waysIn = listOf(WayIn(Position(2411, 3061), Position(2404, 9415)))

    override val waysOut = listOf(Position(2404, 9414))

    override val shut = listOf(Shut(Position(2378, 9452), "The fight against the thermonuclear smoke devil is missing."))

    override val multiCombat = listOf(Area.of(2368, 9408, 2431, 9471))
}
