package game.combat.npcHooks.zulrah

import io.luna.game.model.Position

/**
 * The ground of the shrine in tiles of the real map. Every fight takes place on a copy of it.
 *
 * @author cbartram
 */
object ZulrahShrine {

    /**
     * How many tiles a venom cloud is wide and long.
     */
    const val CLOUD_SIZE = 3

    /**
     * The south western tiles of the venom clouds, from the western arm over the south to the eastern one. Together they
     * cover everything but the tips of both arms.
     */
    private val CLOUDS_WEST = listOf(Position(2262, 3073), Position(2262, 3070), Position(2264, 3068), Position(2266, 3068))
    private val CLOUDS_EAST = listOf(Position(2272, 3073), Position(2272, 3070), Position(2270, 3068), Position(2268, 3068))

    /**
     * The tips of the arms, which stay clear of venom clouds even when the rest of the shrine is full.
     */
    val TIPS = listOf(Position(2263, 3077), Position(2273, 3077))

    /**
     * Where snakelings hatch, one after the other. They take turns between both arms.
     */
    val NESTS = listOf(Position(2263, 3074), Position(2273, 3074), Position(2263, 3071), Position(2273, 3071),
                       Position(2268, 3069))

    /**
     * Where the clouds of a phase with [barrages] barrages go, two for each barrage. Four of them fill the shrine. Fewer
     * leave an arm clear: the one in the east if [eastClear], else the one in the west.
     */
    fun clouds(barrages: Int, eastClear: Boolean): List<List<Position>> {
        val (near, far) = if (eastClear) CLOUDS_WEST to CLOUDS_EAST else CLOUDS_EAST to CLOUDS_WEST
        return when {
            barrages >= 4 -> near.zip(far) { one, other -> listOf(one, other) }
            // The arm, its foot, and the south up to the foot of the other arm.
            barrages == 3 -> listOf(listOf(near[0], near[1]), listOf(near[2], near[3]), listOf(far[3], far[2]))
            else -> listOf(listOf(near[0], near[1]), listOf(near[2], near[3])).take(barrages)
        }
    }

    /**
     * Whether a cloud whose south western tile is [cloud] covers [position].
     */
    fun isInCloud(cloud: Position, position: Position): Boolean =
        position.z == cloud.z && position.x - cloud.x in 0 until CLOUD_SIZE && position.y - cloud.y in 0 until CLOUD_SIZE
}
