package game.skill.woodcutting.cutTree

import api.attr.Attr
import io.luna.game.model.`object`.GameObject

/**
 * The despawn timer of one standing tree, shared by everyone who chops it. It runs down by one on each tick that
 * somebody chops the tree, however many are chopping, and recovers by one on each tick that nobody does. A tree whose
 * timer ran out falls with the next log taken from it.
 *
 * The timer is worked out from the tick of the last chop, so it needs no task. It lives on the tree's [GameObject],
 * which only gets one when somebody chops it, and it goes away with that object.
 *
 * @author cbartram
 */
class TreeDepletion(private val limit: Int) {

    companion object {

        /**
         * The timer of this tree, or `null` if nobody has chopped it.
         */
        var GameObject.depletion by Attr.nullableObj(TreeDepletion::class)

        /**
         * Runs down the timer of [treeObj] for a chop on [tick], starting it on the first one.
         */
        fun chop(treeObj: GameObject, tree: Tree, tick: Long) {
            val timer = treeObj.depletion ?: TreeDepletion(tree.despawnTicks).also { treeObj.depletion = it }
            timer.chop(tick)
        }
    }

    /**
     * The ticks of chopping left before the tree can fall.
     */
    var remaining = limit
        private set

    /**
     * The tick of the last chop, or `null` before the first one.
     */
    private var lastTick: Long? = null

    /**
     * If the next log fells the tree.
     */
    val expired: Boolean
        get() = remaining == 0

    /**
     * Counts a chop on [tick]. Further chops on the same tick change nothing.
     */
    fun chop(tick: Long) {
        val last = lastTick
        if (tick == last) {
            return
        }
        if (last != null) {
            remaining = minOf(limit.toLong(), remaining + (tick - last - 1)).toInt()
        }
        remaining = maxOf(0, remaining - 1)
        lastTick = tick
    }
}
