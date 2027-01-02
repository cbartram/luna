package engine.dungeon.entries

import engine.dungeon.Allowed
import engine.dungeon.Check
import engine.dungeon.Dungeon
import engine.dungeon.Shut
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
        // The south end of the Edgeville Dungeon, with the lair of Obor.
        Area.of(3072, 9792, 3135, 9855))

    override val waysIn = listOf(
        WayIn(Position(3237, 3458), Position(3237, 9859)),
        // The trapdoor of Edgeville.
        WayIn(Position(3097, 3468), Position(3096, 9867))
    )

    override val waysOut = listOf(
        Position(3237, 9858),
        Position(3097, 9867)
    )

    override val shut = listOf(
        Shut(Position(3095, 9832), "The lair of Obor is a private copy"),
        Shut(Position(3095, 9833), "The lair of Obor is a private copy"),
        Shut(Position(3174, 9901), "The lair of Bryophyta is a private copy")
    )

    override val multiCombat = listOf(Area.of(3152, 9856, 3289, 9919))

    override val wilderness = listOf(Area.of(3072, 9920, 3135, 10007))

    override val allowed = listOf(
        Allowed(Check.HANDLER,
            "Crates, sacks and chests: scenery of the 377 map that Luna has nothing in",
            Position(3089, 9899), Position(3090, 9893), Position(3090, 9899), Position(3091, 9893),
            Position(3092, 9893), Position(3094, 9908), Position(3094, 9909), Position(3094, 9910),
            Position(3100, 9904), Position(3101, 9904), Position(3103, 9839), Position(3104, 9839),
            Position(3115, 9974), Position(3119, 9830), Position(3120, 9831), Position(3123, 9835),
            Position(3125, 9883), Position(3127, 9927), Position(3128, 9926), Position(3129, 9865),
            Position(3129, 9876), Position(3129, 9877), Position(3129, 9925), Position(3130, 9875),
            Position(3134, 9927), Position(3134, 9928), Position(3201, 9907), Position(3201, 9909),
            Position(3202, 9908), Position(3202, 9910), Position(3203, 9911)),
        Allowed(Check.NPC,
            "Evil Dave and his rats in his cellar, which Luna has no way down into",
            Position(3075, 9880), Position(3075, 9881), Position(3076, 9880), Position(3076, 9881),
            Position(3076, 9886), Position(3076, 9887), Position(3077, 9883), Position(3077, 9885),
            Position(3078, 9881), Position(3078, 9886), Position(3078, 9894), Position(3079, 9882),
            Position(3079, 9888), Position(3079, 9890), Position(3079, 9895), Position(3080, 9880),
            Position(3080, 9888), Position(3080, 9890), Position(3080, 9893)),
        Allowed(Check.NAMED_TILE,
            "The stairs of Evil Dave's cellar, which Luna has no way down into",
            Position(3076, 9893)),
        Allowed(Check.ITEM,
            "Bones behind the bars of a cage of the 377 map",
            Position(3107, 9823), Position(3109, 9823), Position(3138, 9880), Position(3142, 9880),
            Position(3143, 9878))
    )
}
