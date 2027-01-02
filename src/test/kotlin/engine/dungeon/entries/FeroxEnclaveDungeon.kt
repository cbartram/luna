package engine.dungeon.entries

import engine.dungeon.Dungeon
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The dungeon under the Ferox Enclave, where Madam Sikaro reassembles the Voidwaker.
 *
 * @author cbartram
 */
object FeroxEnclaveDungeon : Dungeon("Ferox Enclave Dungeon") {

    override val areas = listOf(Area.of(3154, 10008, 3199, 10047), Area.of(3156, 9984, 3199, 10007))

    override val waysIn = listOf(WayIn(Position(3153, 3643), Position(3164, 10043)))

    override val waysOut = listOf(Position(3162, 10042))
}
