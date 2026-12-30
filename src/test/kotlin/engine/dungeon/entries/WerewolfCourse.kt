package engine.dungeon.entries

import engine.dungeon.Dungeon
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The werewolf agility course and the skullball field below Canifis.
 *
 * @author cbartram
 */
object WerewolfCourse : Dungeon("Werewolf agility course") {

    override val areas = listOf(Area.of(3520, 9856, 3583, 9919))

    override val waysIn = listOf(WayIn(Position(3543, 3462), Position(3549, 9865)))

    override val waysOut = listOf(Position(3549, 9864))
}
