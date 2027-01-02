package game.combat.npcHooks

import io.luna.game.model.Position

/**
 * The tiles that monsters are about to hit, such as those that a projectile flies to. Every player can see them coming.
 * The fights announce them here for bots, which see no graphics.
 *
 * @author cbartram
 */
object WarnedTiles {

    /**
     * How far away a warning is still of interest, in tiles.
     */
    private const val SIGHT = 15

    private class Warning(val centre: Position, val reach: Int, val hitsAt: Long)

    private val warnings = ArrayList<Warning>()

    /**
     * Announces a hit on each of [centres] and on everything within [reach] tiles of it.
     *
     * @param now The current tick.
     * @param ticks The ticks until the hit.
     */
    fun warn(centres: Collection<Position>, reach: Int, now: Long, ticks: Int) {
        forgetBefore(now)
        centres.mapTo(warnings) { Warning(it, reach, now + ticks) }
    }

    /**
     * Returns the tiles near [position] that are hit after the tick [now].
     */
    fun near(position: Position, now: Long): Set<Position> {
        forgetBefore(now)
        return warnings.filter { it.centre.isWithinDistance(position, SIGHT) }.flatMapTo(HashSet()) { warning ->
            val reach = -warning.reach..warning.reach
            reach.flatMap { x -> reach.map { y -> warning.centre.translate(x, y) } }
        }
    }

    /**
     * Takes back the warnings for single [tiles], where nothing is going to hit any more.
     */
    fun withdraw(tiles: Collection<Position>) {
        warnings.removeIf { it.reach == 0 && it.centre in tiles }
    }

    private fun forgetBefore(now: Long) {
        warnings.removeIf { it.hitsAt <= now }
    }
}
