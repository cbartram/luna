package engine.dungeon.entries

import engine.dungeon.Allowed
import engine.dungeon.Check
import engine.dungeon.Dungeon
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The Taverley Dungeon, and the Entrana dungeon, which shares its squares.
 *
 * @author cbartram
 */
object TaverleyDungeon : Dungeon("Taverley Dungeon") {

    override val areas = listOf(Area.of(2752, 9664, 2983, 9855))

    override val waysIn = listOf(
        WayIn(Position(2884, 3397), Position(2884, 9798)),
        // The ladder of the Entrana dungeon, whose way out is the magic door to the Wilderness.
        WayIn(Position(2820, 3374), Position(2822, 9774))
    )

    override val waysOut = listOf(
        Position(2884, 9797),
        Position(2874, 9750)
    )

    override val allowed = listOf(
        Allowed(Check.HANDLER,
            "Closed chests, coffins, crates, sacks and boxes: scenery of the 377 map that Luna has nothing in",
            Position(2878, 9803), Position(2878, 9807), Position(2891, 9676), Position(2892, 9676),
            Position(2895, 9675), Position(2895, 9686), Position(2895, 9687), Position(2895, 9713),
            Position(2915, 9688), Position(2915, 9698), Position(2916, 9689), Position(2917, 9697),
            Position(2918, 9707), Position(2919, 9706), Position(2928, 9683), Position(2969, 9796)),
        Allowed(Check.HANDLER,
            "The wall of Scorpion Catcher, a quest that Luna lacks",
            Position(2875, 9799)),
        Allowed(Check.NPC,
            "The scorpion of Scorpion Catcher, a quest that Luna lacks, behind its wall",
            Position(2877, 9796)),
        Allowed(Check.NPC,
            "Dwarves of the Dwarven Mine, behind rock from here",
            Position(2965, 9811), Position(2966, 9813), Position(2967, 9813), Position(2968, 9813)),
        Allowed(Check.ITEM,
            "Bones behind a wall or rock of the 377 map",
            Position(2906, 9823), Position(2968, 9771)),
        Allowed(Check.NAMED_TILE,
            "A corner of the area where a dwarf multicannon cannot be set up",
            Position(2944, 9804)),
        Allowed(Check.NAMED_TILE,
            "Tiles of water that a fishing spot moves between",
            Position(2887, 9766), Position(2888, 9766))
    )
}
