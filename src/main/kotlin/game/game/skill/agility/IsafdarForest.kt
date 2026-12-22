package game.skill.agility

import engine.obj.LadderDestination
import game.player.Sound
import io.luna.game.model.Direction
import io.luna.game.model.Position
import io.luna.game.model.EntityState
import io.luna.game.model.mob.MobDeathAction
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.block.ExactMovement
import io.luna.game.model.mob.interact.InteractionPolicy
import io.luna.game.model.mob.interact.InteractionType
import io.luna.game.model.`object`.GameObject
import io.luna.game.model.`object`.ObjectDirection
import io.luna.game.model.path.PathResultType
import io.luna.game.model.path.route.RoutePathfinder
import io.luna.game.model.path.route.RouteStrategy

/**
 * The dense woodland passages in Isafdar, which need level 56 Agility in either direction.
 *
 * @author lare96
 */
object IsafdarForest {

    const val REQUIRED_LEVEL = 56

    /**
     * The passages by the way the player gets through: a low wall, a squeeze between two trunks and a sidestep. The last
     * number of the first two is one of the three passages in a row between Isafdar and Tyras Camp.
     */
    private val LOW_WALLS = setOf(3937, 3999)
    private val DOUBLE_SQUEEZES = setOf(3938, 3998)
    private val SIDE_SQUEEZES = setOf(3939)
    val IDS = LOW_WALLS + DOUBLE_SQUEEZES + SIDE_SQUEEZES

    /**
     * The passage at the west edge of Tyras Camp, the only way on foot to Port Tyras and Zul-Andra. Shrubs cover the
     * tiles before and behind it, so it leads along its south side, from the coast to the camp.
     */
    private val TYRAS_COAST = Position(2173, 3156)
    private val COAST_SIDE = Position(2173, 3155)
    private val CAMP_SIDE = Position(2176, 3155)

    /**
     * How near [forest] a player must come. The camp's side of the passage to the coast only touches a corner of it, so
     * that one counts tiles from its south west corner.
     */
    fun policy(forest: GameObject): InteractionPolicy =
        if (forest.position == TYRAS_COAST) InteractionPolicy(InteractionType.DISTANCE, 3) else InteractionPolicy.STANDARD_SIZE

    /**
     * Finds the native start and finish tiles on opposite sides of the rotated woodland object.
     */
    fun sides(position: Position, direction: ObjectDirection): Pair<Position, Position> =
        if (position == TYRAS_COAST) {
            COAST_SIDE to CAMP_SIDE
        } else if (direction == ObjectDirection.NORTH || direction == ObjectDirection.SOUTH) {
            position.translate(-1, 1) to position.translate(2, 1)
        } else {
            position.translate(1, -1) to position.translate(1, 2)
        }

    /**
     * Selects the native movement direction from the player's side of the object, before approaching its opening.
     */
    fun route(forest: GameObject, from: Position): Pair<Position, Position> {
        val (first, second) = sides(forest.position, forest.direction)
        val forward = if (forest.position == TYRAS_COAST) {
            from.x < CAMP_SIDE.x - 1
        } else if (forest.direction == ObjectDirection.NORTH || forest.direction == ObjectDirection.SOUTH) {
            from.x < forest.position.x
        } else {
            from.y < forest.position.y
        }
        return if (forward) first to second else second to first
    }

    /**
     * Finds a walkable stand beside a native endpoint that can interact with this passage and be walked to after
     * landing. The exact endpoint itself may be inside scenery and must not be required as an ordinary walking tile.
     */
    fun approach(forest: GameObject, start: Position): Position? {
        val collision = forest.world.collisionManager
        val pathfinder = RoutePathfinder(collision, 1, 0, RouteStrategy.NORMAL)
        val candidates = (-1..1).flatMap { dx -> (-1..1).map { dy -> start.translate(dx, dy) } }
            .sortedWith(compareBy<Position> { it.computeLongestDistance(start) }
                .thenBy { kotlin.math.abs(it.x - start.x) + kotlin.math.abs(it.y - start.y) }
                .thenBy { it.x }.thenBy { it.y })
        return candidates.firstOrNull { stand ->
            route(forest, stand).first == start && LadderDestination.canLand(stand) &&
                collision.reached(stand, forest, policy(forest)) &&
                (stand == start || pathfinder.find(start, stand).type == PathResultType.COMPLETE)
        }
    }

    /**
     * Approaches the opening before squeezing through with its native animation and timing.
     */
    fun enter(plr: Player, forest: GameObject) {
        if (forest.id !in IDS || forest.position.z != plr.z || plr.isLocked || !plr.canTraverseIsafdar() ||
            !Agility.checkLevel(plr, REQUIRED_LEVEL)) return
        // TODO Once Regicide exists, passing the forest also needs the elven tracker's directions.
        val (start, destination) = route(forest, plr.position)
        // A click on the passage to the coast also counts from its north side, which is one tile further from the start.
        val radius = AgilityApproach.RADIUS + if (forest.position == TYRAS_COAST) 1 else 0
        if (plr.position.computeLongestDistance(start) > radius) return
        val animation = when (forest.id) {
            in LOW_WALLS -> 839
            in DOUBLE_SQUEEZES -> 749
            else -> 1237
        }
        val sound = when (forest.id) {
            in LOW_WALLS -> Sound.FOREST_LOWWALL
            in DOUBLE_SQUEEZES -> Sound.FOREST_DOUBLESQUEEZE
            else -> Sound.FOREST_SIDESQUEEZE
        }
        val enter = {
            if (!plr.isLocked && plr.canTraverseIsafdar() && forest.state == EntityState.ACTIVE &&
                forest.isVisibleTo(plr) && plr.z == forest.position.z &&
                route(forest, plr.position).first == start && plr.position.computeLongestDistance(start) <= 1 &&
                Agility.checkLevel(plr, REQUIRED_LEVEL)) {
                val entry = plr.position
                plr.submitAction(AgilityAction(plr, listOf(AgilityStep(destination, 4, animation = animation,
                    animationTick = 1, moveStart = 30, moveEnd = 94,
                    exactStart = start, begin = { IsafdarForestMerge.send(plr, forest) },
                    sounds = listOf(AgilitySound(sound, delayCycles = if (forest.id in SIDE_SQUEEZES) 40 else 30)))),
                    "You make your way through the dense forest.", valid = {
                        plr.canTraverseIsafdar() && plr.position == entry && forest.state == EntityState.ACTIVE &&
                            forest.isVisibleTo(plr)
                    }).also { action ->
                    action.onCancel = {
                        plr.exactMove(ExactMovement(plr.lastRegion, plr.position, plr.position, 0, 1,
                            Direction.between(start, destination)))
                        IsafdarForestMerge.cancel(plr, forest)
                    }
                })
            }
        }
        if (plr.position.computeLongestDistance(start) <= 1) {
            enter()
        } else {
            val stand = approach(forest, start) ?: return
            plr.submitAction(AgilityApproach(plr, stand) { enter() })
        }
    }
}

/**
 * Rejects a traversal that outlives its player or an unfinished death sequence.
 */
internal fun Player.canTraverseIsafdar(): Boolean = state == EntityState.ACTIVE && isAlive &&
    actions.getAll(MobDeathAction::class.java).none { !it.isFinished }
