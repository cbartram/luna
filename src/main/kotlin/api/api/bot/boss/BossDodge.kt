package api.bot.boss

import api.bot.Suspendable.waitFor
import api.predef.*
import io.luna.game.model.Direction
import io.luna.game.model.EntityType
import io.luna.game.model.Position
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.bot.Bot
import kotlin.time.Duration.Companion.seconds

/**
 * How a bot gets off the tiles that a boss is about to hit. Clumsy bots do not see every one of them in time.
 *
 * @property bot The bot in the fight.
 * @property warned Gives the tiles that are about to be hit.
 * @property refuge Gives the tile to step to, from the warned tiles and the boss that the bot fights.
 * @author cbartram
 */
internal class BossDodge(private val bot: Bot, private val warned: () -> Set<Position>,
                         private val refuge: (Set<Position>, Npc?) -> Position?) {

    companion object {

        /**
         * How far a bot steps to get out of the way, in tiles.
         */
        const val STEP = 2

        /**
         * How often the most and the least dexterous bots do not see a warning in time.
         */
        private val OVERLOOKS = 0.05..0.25

        private val DIRECTIONS = Direction.ALL - Direction.NONE

        /**
         * Returns the tile to step to from [from] that is not [warned]: the nearest one, and among those one that the
         * bot can go on fighting a boss on the tile [boss] from, as near to him as it gets. It never goes through walls
         * or through the boss.
         *
         * @param reach How far the bot attacks, in tiles.
         * @param open Whether the way from a tile into a direction is open.
         */
        fun refuge(from: Position, warned: Set<Position>, boss: Position?, reach: Int,
                   open: (Position, Direction) -> Boolean): Position? {
            fun fights(tile: Position) = boss == null || tile.computeLongestDistance(boss) <= reach &&
                (reach > 1 || tile.x == boss.x || tile.y == boss.y)
            var edge = setOf(from)
            val seen = hashSetOf(from)
            repeat(STEP) {
                edge = edge.flatMap { tile -> DIRECTIONS.filter { open(tile, it) }.map { tile.translate(1, it) } }
                    .filterTo(LinkedHashSet()) { it != boss && seen.add(it) }
                edge.filter { it !in warned }
                    .minWithOrNull(compareBy({ !fights(it) }, { boss?.computeLongestDistance(it) ?: 0 }))
                    ?.let { return it }
            }
            return null
        }

        /**
         * Whether a player can walk from a tile into a direction.
         */
        fun isOpen(from: Position, direction: Direction): Boolean =
            world.collisionManager.traversable(from, EntityType.PLAYER, direction)
    }

    /**
     * Where the bot stands on a warned tile that it has not seen.
     */
    private var overlooked: Position? = null

    /**
     * Whether the bot sees that it stands on a warned tile.
     */
    fun endangered(): Boolean = bot.position != overlooked && bot.position in warned()

    /**
     * Steps off a warned tile.
     *
     * @param allowed Whether the bot may still act.
     * @return Whether the bot stepped away.
     */
    suspend fun dodge(allowed: () -> Boolean): Boolean {
        val tiles = warned()
        if (bot.position !in tiles) {
            overlooked = null
            return false
        }
        if (bot.position == overlooked) return false
        val clumsiness = 1.0 - bot.personality.dexterity.coerceIn(0.0, 1.0)
        if (rand(OVERLOOKS.start + clumsiness * (OVERLOOKS.endInclusive - OVERLOOKS.start))) {
            overlooked = bot.position
            return false
        }
        val boss = bot.combat.target as? Npc
        var goal = refuge(tiles, boss) ?: return false
        bot.combat.target = null
        bot.navigator.navigate(goal, false)
        waitFor(3.seconds) {
            val left = warned()
            val away = bot.position !in left || !allowed()
            // A bite or a sip stops the bot, and something else can be about to hit the tile it goes to.
            if (!away && (bot.walking.isEmpty || goal in left)) {
                goal = refuge(left, boss) ?: goal
                bot.navigator.navigate(goal, false)
            }
            away
        }
        return true
    }
}
