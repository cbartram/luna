package game.combat.npcHooks.zulrah

import io.luna.game.model.Position

/**
 * Where Zulrah comes up around the shrine. The shrine is a U that is open to the north, and the middle is the water
 * between its arms.
 *
 * @property tile Her south western tile on the real map, of which every fight has a copy.
 * @author cbartram
 */
enum class ZulrahPlace(val tile: Position) {
    MIDDLE(Position(2266, 3073)),
    SOUTH(Position(2266, 3062)),
    EAST(Position(2276, 3071)),
    WEST(Position(2256, 3071));
}
