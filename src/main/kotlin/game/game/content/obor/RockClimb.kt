package game.content.obor

import game.player.Sound
import io.luna.game.action.impl.LockedAction
import io.luna.game.model.Direction
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.block.Animation
import io.luna.game.model.mob.block.ExactMovement

/**
 * Takes a player over the rocks between the ledge and the pit of Obor, to the other side of them.
 *
 * @author cbartram
 */
class RockClimb private constructor(player: Player, private val start: Position, private val end: Position) :
    LockedAction(player) {

    companion object {

        /**
         * How many ticks it takes.
         */
        const val TICKS = 3

        /**
         * Client cycles until the player leaves the start, and until they reach the end.
         */
        private const val LEAVES_AT = 10
        private const val ARRIVES_AT = 90

        private const val CLIMB = 1148

        /**
         * Sends [player] over the rocks, which they have to stand in front of. [real] is the tile of the real lair that
         * they are on.
         */
        fun start(player: Player, real: Position) {
            val rows = when (real.y) {
                OborLair.TOP -> OborLair.BOTTOM - OborLair.TOP
                OborLair.BOTTOM -> OborLair.TOP - OborLair.BOTTOM
                else -> return
            }
            player.submitAction(RockClimb(player, player.position, player.position.translate(0, rows)))
        }
    }

    private fun canClimb() = mob.isAlive && mob.state == EntityState.ACTIVE && mob.position == start

    override fun beforeLock(): Boolean = !mob.isLocked && canClimb()

    override fun onLock() {
        mob.walking.clear()
        mob.animation(Animation(CLIMB))
        mob.playSound(Sound.CLIMBING_LOOP)
        // The climber faces the rocks going up, and the ledge going down.
        mob.exactMove(ExactMovement(start, end, LEAVES_AT, ARRIVES_AT, Direction.NORTH))
    }

    override fun run(): Boolean {
        if (!canClimb()) return true
        if (executions + 1 < TICKS) {
            mob.playSound(Sound.CLIMBING_LOOP)
            return false
        }
        mob.move(end)
        return true
    }

    override fun onUnlock() {
        mob.walking.clear()
    }
}
