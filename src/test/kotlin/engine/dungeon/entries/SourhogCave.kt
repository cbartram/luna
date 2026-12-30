package engine.dungeon.entries

import engine.dungeon.Dungeon
import engine.dungeon.Passage
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The Sourhog Cave, with its blockage.
 *
 * @author cbartram
 */
object SourhogCave : Dungeon("Sourhog Cave") {

    override val areas = listOf(Area.of(3136, 9664, 3199, 9727))

    override val waysIn = listOf(WayIn(Position(3150, 3347), Position(3158, 9713)))

    override val waysOut = listOf(Position(3157, 9714))

    override val passages = listOf(Passage(Position(3156, 9704), Position(3156, 9703), Position(3156, 9705)),
                                   Passage(Position(3156, 9704), Position(3156, 9705), Position(3156, 9703)))
}
