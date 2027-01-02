package api.bot.boss

import api.predef.*
import api.predef.ext.schedule
import io.luna.game.model.Position
import io.luna.game.model.mob.bot.Bot

/**
 * Looks at the floor for [bot] on every tick and steps aside, also while its script eats, drinks, prays or rests. Clumsy bots
 * do not see every warning.
 *
 * @property warned Gives the tiles that are about to be hit.
 * @property isOn Whether the bot is still in the fight. Once it is not, the watch ends until the next [start].
 * @property overlooks Rolls whether the bot does not see a warning, which it has the given chance for.
 * @property walk Takes the bot to that tile, given the warned ones.
 * @property noticesAfter After how many ticks a bot sees the tile under it that it had not seen.
 * @property refuge Gives the tile to step to, from the warned ones, or `null` if there is none.
 * @author cbartram
 */
internal class StrikeWatch(private val bot: Bot, private val warned: () -> Set<Position>, private val isOn: () -> Boolean,
                           private val overlooks: (Double) -> Boolean = { rand(it) },
                           private val walk: (Position, Set<Position>) -> Unit =
                               { goal, _ -> bot.navigator.navigate(goal, false) },
                           private val noticesAfter: Long = Long.MAX_VALUE,
                           private val refuge: (Set<Position>) -> Position?) {

    private companion object {

        /**
         * How often the most and the least dexterous bots do not see a warning.
         */
        val OVERLOOKS = 0.05..0.25
    }

    private var isRunning = false
    private var isStepping = false

    /**
     * Where the bot stands on a warned tile that it has not seen.
     */
    private var overlooked: Position? = null

    /**
     * When the bot overlooked it.
     */
    private var overlookedAt = 0L

    private fun isOverlooked(): Boolean = bot.position == overlooked &&
        (noticesAfter == Long.MAX_VALUE || bot.world.currentTick - overlookedAt < noticesAfter)

    /**
     * Whether the bot sees that it stands on a warned tile.
     */
    fun isInDanger(): Boolean = !isOverlooked() && bot.position in warned()

    fun start() {
        if (isRunning) return
        isRunning = true
        bot.world.schedule(1) { task ->
            if (isOn()) look() else {
                isRunning = false
                task.cancel()
            }
        }
    }

    /**
     * Steps off a warned tile, and goes on until the bot is off it. Something else can have stopped it on the way.
     */
    internal fun look() {
        val tiles = warned()
        if (bot.position !in tiles) {
            overlooked = null
            isStepping = false
            return
        }
        if (!isStepping) {
            if (isOverlooked()) return
            val clumsiness = 1.0 - bot.personality.dexterity.coerceIn(0.0, 1.0)
            // A tile that the bot has overlooked once gets its attention the next time.
            if (bot.position != overlooked &&
                overlooks(OVERLOOKS.start + clumsiness * (OVERLOOKS.endInclusive - OVERLOOKS.start))) {
                overlooked = bot.position
                if (noticesAfter != Long.MAX_VALUE) overlookedAt = bot.world.currentTick
                return
            }
        }
        val goal = refuge(tiles) ?: return
        isStepping = true
        bot.combat.target = null
        walk(goal, tiles)
    }
}
