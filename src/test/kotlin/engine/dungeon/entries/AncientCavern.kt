package engine.dungeon.entries

import engine.dungeon.Dungeon
import engine.dungeon.Shut
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The Ancient Cavern below the Baxtorian Falls, with the dragon forge behind its steps.
 *
 * @author cbartram
 */
object AncientCavern : Dungeon("Ancient Cavern") {

    override val areas = listOf(Area.of(1728, 5248, 1791, 5375))

    override val waysIn = listOf(WayIn(Position(2510, 3506), Position(1768, 5366, 1)))

    override val waysOut = listOf(Position(1742, 5352), Position(1761, 5362))

    override val shut = listOf(Shut(Position(1759, 5343, 1), "Dragon Slayer II, which opens the forge, is missing."))
}
