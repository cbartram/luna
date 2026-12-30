package engine.player

import engine.controllers.WildernessLocatableController
import game.content.grandTree.GrandTree.imprisoned
import io.luna.Luna
import io.luna.game.model.Direction
import io.luna.game.model.EntityType
import io.luna.game.model.Position
import io.luna.game.model.World
import io.luna.game.model.collision.CollisionFlag
import io.luna.game.model.mob.Player
import io.luna.game.model.`object`.GameObject
import io.luna.game.model.`object`.ObjectGroup
import org.apache.logging.log4j.LogManager

/**
 * Moves a player or bot who logs in on a tile that the map does not let anyone leave, such as one where a counter or a
 * wall stands since the map changed.
 *
 * A tile with a way out costs four collision checks and no search,
 * unless it is one of the [SEALED] tiles. A tile without one is left alone while something
 * temporary stands on or beside it, or a door closes one of its sides, and in chunks without map data, which private
 * maps use.
 *
 * The new tile is the nearest one on the same floor from which [OPEN_GROUND] tiles can be walked to, at most [RADIUS]
 * steps away, without going through a wall. It is never on the other side of the Wilderness border. Without such a tile the player goes home,
 * except in the Wilderness, where they stay. A prisoner of the Grand Tree stays in the cage.
 *
 * @author cbartram
 */
object LoginRescue {

    /**
     * How far from the saved tile a free one is looked for, in steps.
     */
    const val RADIUS = 5

    /**
     * How many tiles have to be in reach of a new tile, so that it is not a gap between counters or rocks.
     */
    const val OPEN_GROUND = 12

    /**
     * Tiles of the Shade catacombs that are closed in within pockets of a few tiles, so that a step can be taken off
     * them but the hall can't be reached, mapped to the free tile of the hall beside them.
     */
    private val SEALED: Map<Position, Position> = mapOf(
        Position(3515, 9666) to Position(3514, 9666),
        Position(3515, 9667) to Position(3514, 9667),
        Position(3515, 9687) to Position(3514, 9687),
        Position(3515, 9688) to Position(3514, 9688),
        Position(3516, 9686) to Position(3515, 9686),
        Position(3516, 9687) to Position(3515, 9686),
        Position(3517, 9685) to Position(3516, 9685),
        Position(3517, 9686) to Position(3516, 9685))

    private val logger = LogManager.getLogger()

    private val SIDES = listOf(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST)

    /**
     * Moves [plr] if the tile they stand on can't be left.
     */
    fun rescue(plr: Player) {
        if (plr.imprisoned) {
            return
        }
        val to = destination(plr.world, plr.position, Luna.settings().game().startingPosition()) ?: return
        logger.info("Moved {} from {} to {}, which the map did not let them leave.", plr.username, plr.position, to)
        plr.move(to)
    }

    /**
     * Where someone who logs in at [start] has to be moved to, or `null` if they stay.
     */
    fun destination(world: World, start: Position, home: Position): Position? {
        SEALED[start]?.let { return it }
        if (world.chunks.load(start).isUntraversable || leavable(world, start) || held(world, start)) {
            return null
        }
        val wild = WildernessLocatableController.levelAt(start) > 0
        val seen = hashSetOf(start)
        var edge = listOf(start)
        repeat(RADIUS) {
            val next = ArrayList<Position>()
            for (from in edge) {
                for (side in SIDES) {
                    val to = from.translate(1, side)
                    if (wallBetween(world, from, to, side) || !seen.add(to)) {
                        continue
                    }
                    if ((WildernessLocatableController.levelAt(to) > 0) == wild &&
                        !solid(world, to) && open(world, to)) {
                        return to
                    }
                    next += to
                }
            }
            edge = next
        }
        return if (wild) null else home
    }

    /**
     * If a step off [position] can be taken to any side. A diagonal step needs two of these.
     */
    private fun leavable(world: World, position: Position) =
        SIDES.any { world.collisionManager.traversable(position, EntityType.PLAYER, it) }

    /**
     * If something stands on [position] that nobody can walk onto, such as a counter, a tree or water.
     */
    private fun solid(world: World, position: Position) =
        flags(world, position) and (CollisionFlag.LOC or CollisionFlag.FLOOR_BLOCKED) != 0

    /**
     * If [OPEN_GROUND] tiles, [position] among them, can be walked to from [position].
     */
    private fun open(world: World, position: Position): Boolean {
        val seen = hashSetOf(position)
        val queue = ArrayDeque(listOf(position))
        while (queue.isNotEmpty() && seen.size < OPEN_GROUND) {
            val from = queue.removeFirst()
            for (side in SIDES) {
                val to = from.translate(1, side)
                if (world.collisionManager.traversable(from, EntityType.PLAYER, side) && seen.add(to)) {
                    queue.add(to)
                }
            }
        }
        return seen.size >= OPEN_GROUND
    }

    /**
     * If something that opens or goes away again may be what closes [position] in: an object that was added to the map
     * on or beside it, or a door, gate or curtain in the wall of a side that is free behind it.
     */
    private fun held(world: World, position: Position): Boolean {
        fun any(tile: Position, test: (GameObject) -> Boolean) = world.objects.findAll(tile).anyMatch { test(it) }
        return any(position) { it.isDynamic } || SIDES.any { side ->
            val to = position.translate(1, side)
            any(to) { it.isDynamic } || !solid(world, to) && wallBetween(world, position, to, side) &&
                    (any(position, ::opens) || any(to, ::opens))
        }
    }

    private fun opens(obj: GameObject) = obj.objectType.group == ObjectGroup.WALL && "Open" in obj.def().actions

    private fun wallBetween(world: World, from: Position, to: Position, side: Direction): Boolean {
        val (near, far) = when (side) {
            Direction.NORTH -> CollisionFlag.WALL_NORTH to CollisionFlag.WALL_SOUTH
            Direction.EAST -> CollisionFlag.WALL_EAST to CollisionFlag.WALL_WEST
            Direction.SOUTH -> CollisionFlag.WALL_SOUTH to CollisionFlag.WALL_NORTH
            else -> CollisionFlag.WALL_WEST to CollisionFlag.WALL_EAST
        }
        return flags(world, from) and near != 0 || flags(world, to) and far != 0
    }

    private fun flags(world: World, position: Position) =
        world.chunks.load(position).matrices[position.z].get(position.x % 8, position.y % 8)
}
