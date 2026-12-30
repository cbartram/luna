package engine.dungeon.entries

import engine.dungeon.Allowed
import engine.dungeon.Check
import engine.dungeon.Dungeon
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The volcano dungeon of Karamja with Elvarg's lair below Crandor.
 *
 * @author cbartram
 */
object KaramjaVolcano : Dungeon("Karamja volcano") {

    override val areas = listOf(Area.of(2816, 9536, 2879, 9663))

    override val waysIn = listOf(
        WayIn(Position(2856, 3168), Position(2855, 9568)),
        WayIn(Position(2833, 3255), Position(2833, 9658)),
        // Back from the TzHaar city.
        WayIn(Position(2479, 5176), Position(2862, 9572)))

    override val waysOut = listOf(
        Position(2856, 9569),
        Position(2833, 9657),
        Position(2863, 9571))

    override val allowed = listOf(
        Allowed(Check.ITEM, Position(2842, 9552), "a 377 item spawn in the rock of the volcano square, which is unchanged"))
}
