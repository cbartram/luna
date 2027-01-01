package game.content.darkness

import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * A place too dark to see in without a light.
 *
 * @param darkness How dark it is, from 1 to 3. Each point of light lifts one.
 * @param areas Where it is.
 * @author TheLining
 */
enum class DarkArea(val darkness: Int, vararg val areas: Area) {
    LUMBRIDGE_SWAMP_CAVES(darkness = 3, Area.of(3145, 9540, 3258, 9600)),
    CAVE_GOBLIN_MINE(darkness = 3, Area.of(3221, 9602, 3325, 9657)),
    GENIE_CAVE(darkness = 3, Area.of(3369, 9299, 3377, 9312)),
    GIANT_MOLE_LAIR(darkness = 3, Area.of(1732, 5133, 1787, 5244)),
    CHASM_OF_TEARS(darkness = 2, Area.of(3200, 9472, 3263, 9535, 2)),
    DORGESH_KAAN_CAVES(darkness = 3, Area.of(2688, 5184, 2751, 5247, 0)),
    SLAYER_TOWER_BASEMENT(darkness = 1, Area.of(3392, 9920, 3455, 9983, 3)),
    TEMPLE_OF_IKOV_LOWER_ROOM(darkness = 1, Area.of(2639, 9760, 2655, 9767)),
    MOS_LE_HARMLESS_CAVE(darkness = 3, Area.of(3712, 9344, 3775, 9471), Area.of(3776, 9408, 3839, 9471));

    companion object {

        /**
         * The darkness that stops players seeing to fight, where insects bite anyone without a light.
         */
        const val PITCH_DARK = 3

        /**
         * The dark area at [position], if any.
         */
        fun forPosition(position: Position): DarkArea? = entries.firstOrNull { area ->
            area.areas.any { it.contains(position) }
        }
    }
}
