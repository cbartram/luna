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

    override val areas = listOf(Area.of(2816, 9664, 2975, 9855))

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
        Allowed(Check.ITEM, Position(2906, 9823),
            "Bones behind the wall of a cell of the 377 map"),
        Allowed(Check.ITEM, Position(2968, 9771),
            "Bones behind rock of the 377 map"),
        Allowed(Check.HANDLER, Position(2928, 9683),
            "Sacks: scenery of the 377 map that Luna has nothing in"),
        Allowed(Check.HANDLER, Position(2969, 9796),
            "A crate: scenery of the 377 map that Luna has nothing in"),
        Allowed(Check.HANDLER, Position(2895, 9713),
            "Boxes: scenery of the 377 map that Luna has nothing in"),
        Allowed(Check.HANDLER, Area.of(2890, 9674, 2897, 9688),
            "Closed chests: scenery of the 377 map that Luna has nothing in"),
        Allowed(Check.HANDLER, Area.of(2914, 9687, 2920, 9707),
            "Crates: scenery of the 377 map that Luna has nothing in"),
        Allowed(Check.HANDLER, Area.of(2877, 9802, 2879, 9808),
            "Coffins: scenery of the 377 map that Luna has nothing in"),
        Allowed(Check.HANDLER, Position(2875, 9799),
            "The wall of Scorpion Catcher, a quest that Luna lacks"),
        Allowed(Check.NPC, Position(2877, 9796),
            "The scorpion of Scorpion Catcher, a quest that Luna lacks, behind its wall"),
        Allowed(Check.NPC, Area.of(2944, 9771, 2975, 9855),
            "Dwarves of the Dwarven Mine, behind rock from here"),
        Allowed(Check.NAMED_TILE, Position(2944, 9804),
            "A corner of the area where a dwarf multicannon cannot be set up"),
        Allowed(Check.NAMED_TILE, Area.of(2884, 9766, 2892, 9766),
            "Tiles of water that a fishing spot moves between")
    )
}
