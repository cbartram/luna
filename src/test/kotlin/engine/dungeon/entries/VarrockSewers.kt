package engine.dungeon.entries

import engine.dungeon.Allowed
import engine.dungeon.Check
import engine.dungeon.Dungeon
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The Varrock Sewers with the Edgeville Dungeon, which they run into.
 *
 * @author cbartram
 */
object VarrockSewers : Dungeon("Varrock Sewers") {

    override val areas = listOf(Area.of(3072, 9856, 3289, 10007),
        // The south end of the Edgeville Dungeon.
        Area.of(3072, 9820, 3135, 9855))

    override val waysIn = listOf(
        WayIn(Position(3237, 3458), Position(3237, 9859)),
        // The trapdoor of Edgeville.
        WayIn(Position(3097, 3468), Position(3096, 9867))
    )

    override val waysOut = listOf(
        Position(3237, 9858),
        Position(3097, 9867)
    )

    override val multiCombat = listOf(Area.of(3152, 9856, 3289, 9919))

    override val wilderness = listOf(Area.of(3072, 9920, 3135, 10007))

    override val allowed = listOf(
        Allowed(Check.HANDLER, Area.of(3103, 9830, 3123, 9839),
            "Crates: scenery of the 377 map that Luna has nothing in"),
        Allowed(Check.NPC, Area.of(3074, 9878, 3081, 9896),
            "Evil Dave and his rats in his cellar, which Luna has no way down into"),
        Allowed(Check.NAMED_TILE, Position(3076, 9893),
            "The stairs of Evil Dave's cellar, which Luna has no way down into"),
        Allowed(Check.ITEM, Area.of(3138, 9878, 3143, 9880),
            "Bones behind the bars of a cage of the 377 map"),
        Allowed(Check.ITEM, Area.of(3107, 9823, 3109, 9823),
            "Bones behind the bars of a cage of the 377 map"),
        Allowed(Check.HANDLER, Area.of(3089, 9893, 3101, 9910),
            "Crates and chests: scenery of the 377 map that Luna has nothing in"),
        Allowed(Check.HANDLER, Area.of(3115, 9865, 3135, 9974),
            "Crates, sacks and chests: scenery of the 377 map that Luna has nothing in"),
        Allowed(Check.HANDLER, Area.of(3201, 9907, 3203, 9911),
            "Crates: scenery of the 377 map that Luna has nothing in")
    )
}
