package engine.dungeon.entries

import engine.dungeon.Allowed
import engine.dungeon.Check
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

    override val areas = listOf(Area.of(2984, 9664, 3071, 9855),
        // The western caves of the mine. The room of the magic axes and the upper level of Taverley are not part of it.
        Area.of(2956, 9796, 2983, 9855))

    override val waysIn = listOf(
        // The stairs in Falador, the ladder of the guild and the trapdoor at Ice Mountain.
        WayIn(Position(3058, 3376), Position(3058, 9776)),
        WayIn(Position(3019, 3340), Position(3019, 9741)),
        WayIn(Position(3019, 3450), Position(3019, 9848))
    )

    override val waysOut = listOf(
        Position(3059, 9776),
        Position(3019, 9740),
        Position(3019, 9850)
    )

    override val multiCombat = listOf(Area.of(2962, 9806, 2975, 9819))

    override val allowed = listOf(
        Allowed(Check.HANDLER,
            "Closed chests, crates, sacks, boxes and mine carts: scenery of the 377 map that Luna has nothing in",
            Position(2962, 9809), Position(2963, 9807), Position(2966, 9805), Position(2967, 9806),
            Position(2991, 9828), Position(2992, 9828), Position(3000, 9798), Position(3002, 9795),
            Position(3003, 9795), Position(3015, 9848), Position(3016, 9850), Position(3016, 9851),
            Position(3017, 9845), Position(3017, 9846), Position(3017, 9852), Position(3020, 9817),
            Position(3020, 9819), Position(3023, 9841), Position(3023, 9842), Position(3025, 9821),
            Position(3033, 9843), Position(3034, 9843), Position(3034, 9849), Position(3035, 9842),
            Position(3035, 9849), Position(3036, 9848), Position(3037, 9849), Position(3040, 9844),
            Position(3041, 9819), Position(3041, 9820), Position(3060, 9839)),
        Allowed(Check.HANDLER,
            "The chests of the newer guild chamber, which are the same 377 chest",
            Position(3028, 9746), Position(3034, 9748)),
        Allowed(Check.NAMED_TILE,
            "Corners of the areas where a dwarf multicannon cannot be set up",
            Position(3071, 9855), Position(2999, 9792), Position(3071, 9804), Position(3008, 9728),
            Position(2999, 9696), Position(3063, 9727))
    )
}
