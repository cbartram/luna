package engine.dungeon.entries

import engine.dungeon.Allowed
import engine.dungeon.Check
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

    override val allowed = listOf(
        Allowed(Check.HANDLER,
            "Closed chests, crates, sacks and the levers of Family Crest: scenery of the 377 map without a script",
            Position(2693, 9685), Position(2698, 9684), Position(2700, 9685), Position(2724, 9668),
            Position(2723, 9666), Position(2724, 9671), Position(2717, 9717), Position(2723, 9667),
            Position(2718, 9718), Position(2724, 9669), Position(2722, 9710), Position(2722, 9718))
    )
}
