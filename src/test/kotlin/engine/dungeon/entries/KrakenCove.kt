package engine.dungeon.entries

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
}
