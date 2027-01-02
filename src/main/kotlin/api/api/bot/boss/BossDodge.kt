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
 * @property walk Takes the bot to the tile, given the warned tiles.
 * @property noticesAfter After how many ticks a bot sees the tile under it that it had not seen.
 * @author cbartram
 */
internal class BossDodge(private val bot: Bot, private val warned: () -> Set<Position>,
                         private val refuge: (Set<Position>, Npc?) -> Position?,
                         private val walk: (Position, Set<Position>) -> Unit =
                             { goal, _ -> bot.navigator.navigate(goal, false) },
                         private val noticesAfter: Long = Long.MAX_VALUE) {

    companion object {

        /**
         * How far a bot steps to get out of the way, in tiles.
         */
        const val STEP = 4

        /**
         * How often the most and the least dexterous bots do not see a warning in time.
         */
        private val OVERLOOKS = 0.05..0.25

        private val DIRECTIONS = Direction.ALL - Direction.NONE

        /**
         * The longest way that [route] looks for, in tiles.
         */
        private const val LONGEST_ROUTE = 12

        /**
         * Returns the tiles to walk from [from] to [goal] one by one, over none of [avoid] if there is such a way, or an
         * empty list if there is no short one.
         */
        fun route(from: Position, goal: Position, avoid: Set<Position>,
                  open: (Position, Direction) -> Boolean): List<Position> {
            fun search(blocked: Set<Position>): List<Position> {
                val before = HashMap<Position, Position>()
                var edge = listOf(from)
                repeat(LONGEST_ROUTE) {
                    val next = ArrayList<Position>()
                    for (tile in edge) for (direction in DIRECTIONS) {
                        if (!open(tile, direction)) continue
                        val step = tile.translate(1, direction)
                        if (step == from || step in before || step in blocked) continue
                        before[step] = tile
                        next += step
                    }
                    if (goal in before) return generateSequence(goal) { before[it] }.takeWhile { it != from }.toList()
                        .asReversed()
                    edge = next
                }
                return emptyList()
            }
            return search(avoid).ifEmpty { search(emptySet()) }
        }

        /**
         * Makes [bot] walk the tiles of [path] and no others.
         */
        fun follow(bot: Bot, path: List<Position>) {
            bot.navigator.cancel()
            bot.walking.replacePath(java.util.ArrayDeque(path))
        }

        /**
         * Returns the tile to step to from [from] that is not [warned]: the nearest one, and among those one that the
         * bot can go on fighting a boss on the tile [boss] from, as near to him as it gets. It never goes through walls
         * or through the boss.
         *
         * @param reach How far the bot attacks, in tiles.
         * @param open Whether the way from a tile into a direction is open.
         */
        fun refuge(from: Position, warned: Set<Position>, boss: Position?, reach: Int,
                   open: (Position, Direction) -> Boolean): Position? = refuge(from, warned, boss, 1, reach, open)

        /**
         * Returns the tile to step to, as above, for a boss on [size] by [size] tiles whose south western one is [boss].
         * Who stands below him already can walk through him to get out.
         */
        fun refuge(from: Position, warned: Set<Position>, boss: Position?, size: Int, reach: Int,
                   open: (Position, Direction) -> Boolean): Position? {
            fun gap(tile: Int, start: Int) = maxOf(start - tile, tile - (start + size - 1), 0)
            fun distance(tile: Position) = if (boss == null) 0 else maxOf(gap(tile.x, boss.x), gap(tile.y, boss.y))
            fun fights(tile: Position) = boss == null || distance(tile) <= reach &&
                (reach > 1 || gap(tile.x, boss.x) == 0 || gap(tile.y, boss.y) == 0)
            val below = boss != null && distance(from) == 0
            var edge = setOf(from)
            val seen = hashSetOf(from)
            repeat(STEP) {
                edge = edge.flatMap { tile -> DIRECTIONS.filter { open(tile, it) }.map { tile.translate(1, it) } }
                    .filterTo(LinkedHashSet()) { (below || boss == null || distance(it) > 0) && seen.add(it) }
                edge.filter { it !in warned && (boss == null || distance(it) > 0) }
                    .minWithOrNull(compareBy({ !fights(it) }, { distance(it) }))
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
     * When the bot overlooked it.
     */
    private var overlookedAt = 0L

    private fun isOverlooked(): Boolean =
        bot.position == overlooked && bot.world.currentTick - overlookedAt < noticesAfter

    /**
     * Whether the bot sees that it stands on a warned tile.
     */
    fun endangered(): Boolean = !isOverlooked() && bot.position in warned()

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
        if (isOverlooked()) return false
        val clumsiness = 1.0 - bot.personality.dexterity.coerceIn(0.0, 1.0)
        // A tile that the bot has overlooked once gets its attention the next time.
        if (bot.position != overlooked &&
            rand(OVERLOOKS.start + clumsiness * (OVERLOOKS.endInclusive - OVERLOOKS.start))) {
            overlooked = bot.position
            overlookedAt = bot.world.currentTick
            return false
        }
        val boss = bot.combat.target as? Npc
        var goal = refuge(tiles, boss) ?: return false
        bot.combat.target = null
        walk(goal, tiles)
        waitFor(3.seconds) {
            val left = warned()
            val away = bot.position !in left || !allowed()
            // A bite or a sip stops the bot, and something else can be about to hit the tile it goes to.
            if (!away && (bot.walking.isEmpty || goal in left)) {
                goal = refuge(left, boss) ?: goal
                walk(goal, left)
            }
            away
        }
        return true
    }
}
