package engine.dungeon.entries

import engine.dungeon.Allowed
import engine.dungeon.Check
import engine.dungeon.Dungeon
import engine.dungeon.Shut
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The Kraken Cove north of Piscatoris, with the closed lair of the Kraken.
 *
 * @author cbartram
 */
object KrakenCove : Dungeon("Kraken Cove") {

    override val areas = listOf(Area.of(2240, 9984, 2303, 10047))

    override val waysIn = listOf(WayIn(Position(2277, 3611), Position(2276, 9988)))

    override val waysOut = listOf(Position(2276, 9987))

    override val shut = listOf(Shut(Position(2280, 10017), "The fight against the Kraken is missing."))

    override val allowed = listOf(Allowed(Check.NPC,
        "The whirlpools turn in the water, where the krakens are fought from the shore.",
        Position(2245, 10026), Position(2246, 10013), Position(2246, 10019), Position(2254, 10035),
        Position(2255, 10024), Position(2255, 10029), Position(2257, 10039), Position(2259, 9996),
        Position(2259, 10021), Position(2261, 10016), Position(2264, 10003), Position(2266, 10011),
        Position(2267, 9993), Position(2267, 9996), Position(2270, 9989), Position(2274, 10009),
        Position(2280, 10010), Position(2285, 10005), Position(2291, 10016), Position(2292, 9991),
        Position(2296, 9992), Position(2296, 10002), Position(2297, 9998), Position(2298, 10010),
        Position(2298, 10017)))
}
