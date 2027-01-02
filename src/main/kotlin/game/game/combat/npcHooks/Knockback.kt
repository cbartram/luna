package game.combat.npcHooks

import api.predef.ext.*
import engine.combat.status.BasicStatusEffect
import engine.combat.status.StatusEffectType
import io.luna.game.model.Direction
import io.luna.game.model.EntityType
import io.luna.game.model.Position
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.block.Animation
import io.luna.game.model.mob.block.Animation.AnimationPriority
import io.luna.game.model.mob.block.ExactMovement

/**
 * Throws players through the air.
 *
 * @author cbartram
 */
object Knockback {

    /**
     * A player who flies backwards.
     */
    private const val THROWN_BACK = 1157

    /**
     * Client cycles that the flight takes, which is one tick.
     */
    private const val FLIGHT_CYCLES = 30

    /**
     * Returns where somebody on [start] lands who is thrown up to [tiles] tiles towards [direction]. The first step that
     * [canStep] refuses ends the flight.
     */
    fun landing(start: Position, direction: Direction, tiles: Int, canStep: (Position, Direction) -> Boolean): Position {
        var end = start
        repeat(tiles) {
            if (!canStep(end, direction)) return end
            end = end.translate(1, direction)
        }
        return end
    }

    /**
     * Throws [player] up to [tiles] tiles away from [source], unless there is a wall behind them. They stop what they are
     * doing in any case, and can do nothing for [stunTicks] ticks.
     *
     * @return How many tiles they flew.
     */
    fun throwBack(player: Player, source: Position, tiles: Int, stunTicks: Int): Int {
        val start = player.position
        val away = Direction.between(source, start).takeUnless { it == Direction.NONE } ?: Direction.SOUTH
        val end = landing(start, away, tiles) { from, direction ->
            player.world.collisionManager.traversable(from, EntityType.PLAYER, direction)
        }
        player.interact(null)
        player.navigator.cancel()
        player.walking.clear()
        player.combat.target = null
        if (end != start) {
            player.exactMove(ExactMovement(start, end, 0, FLIGHT_CYCLES, Direction.between(end, start)))
            player.move(end)
            player.animation(Animation(THROWN_BACK, AnimationPriority.HIGH))
        }
        stun(player, stunTicks)
        return end.computeLongestDistance(start)
    }

    /**
     * Makes [player] unable to do anything for [ticks] ticks from now on.
     */
    fun stun(player: Player, ticks: Int) {
        player.status.add(BasicStatusEffect(player, StatusEffectType.STUNNED, ticks.ticks, refreshable = true))
    }
}
