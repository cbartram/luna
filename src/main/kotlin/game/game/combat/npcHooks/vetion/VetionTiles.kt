package game.combat.npcHooks.vetion

import api.predef.*
import io.luna.game.model.Direction
import io.luna.game.model.EntityType
import io.luna.game.model.Position
import io.luna.game.model.area.Area
import io.luna.game.model.mob.Npc
import java.util.ArrayDeque
import kotlin.random.Random

/**
 * Which tiles Vet'ion and Calvar'ion hit, and where their hounds appear. Both stand on 3x3 tiles, and [Npc.getPosition]
 * is the south western one.
 *
 * @author cbartram
 */
object VetionTiles {

    /**
     * How many tiles the boss takes up in each direction.
     */
    const val SIZE = 3
    private const val HOUND_SIZE = 2

    /**
     * How many bolts strike at random besides those at players, and how far from his middle.
     */
    const val STRAY_BOLTS = 4
    const val STRAY_REACH = 8

    /**
     * How far from his middle the lightning of his rebirth strikes. Nothing hits the tiles that he stands on.
     */
    const val RING_REACH = 3

    /**
     * How far from his middle the hounds appear at most.
     */
    const val HOUND_REACH = 6

    private val floors = HashMap<Area, Set<Position>>()

    /**
     * The middle of a boss at [boss].
     */
    fun middle(boss: Position): Position = boss.translate(1, 1)

    /**
     * Returns the tiles of [area] that can be walked to from [boss]. Players and monsters in the way do not count, because
     * the tiles are only worked out once.
     */
    fun floor(area: Area, boss: Position): Set<Position> = floors.getOrPut(area) {
        val found = hashSetOf(boss)
        val open = ArrayDeque(found)
        while (open.isNotEmpty()) {
            val from = open.removeFirst()
            for (direction in Direction.WNES) {
                val next = from.translate(1, direction)
                if (next in area && next !in found &&
                    world.collisionManager.traversable(from, EntityType.PLAYER, direction)) {
                    found += next
                    open += next
                }
            }
        }
        found
    }

    /**
     * Returns where lightning strikes: on or next to each of [players], and at random around the [boss].
     *
     * @param most The most bolts at once.
     */
    fun bolts(boss: Position, players: List<Position>, floor: Set<Position>, most: Int, random: Random): List<Position> {
        val aimed = players.shuffled(random).take(most).map { player ->
            around(player, 1).filter { it == player || it in floor }.random(random)
        }
        val middle = middle(boss)
        val strays = floor.filter { it.isWithinDistance(middle, STRAY_REACH) && it !in aimed }
            .shuffled(random)
        return aimed + strays.take(minOf(STRAY_BOLTS, most - aimed.size))
    }

    /**
     * Returns where lightning strikes when the boss at [boss] rises again: every other tile of a ring around him.
     */
    fun ring(boss: Position): List<Position> {
        val middle = middle(boss)
        return around(middle, RING_REACH).filter {
            it.computeLongestDistance(middle) == RING_REACH && (it.x - middle.x + it.y - middle.y) % 2 == 0
        }
    }

    /**
     * Returns the tiles that a shield bash at [target] hits. That is always where the boss himself stands. If [allRound]
     * or if the target stands below him, it also is one tile all around him, and otherwise two rows on the side or the
     * corner of the target.
     */
    fun bash(boss: Position, target: Position, allRound: Boolean): Set<Position> {
        val own = square(boss, SIZE)
        val x = side(target.x - boss.x)
        val y = side(target.y - boss.y)
        return own + when {
            allRound || x == 0 && y == 0 -> square(boss.translate(-1, -1), SIZE + 2)
            x != 0 && y != 0 -> square(boss.translate(if (x > 0) 1 else -2, if (y > 0) 1 else -2), SIZE + 1)
            else -> (1..2).flatMap { row ->
                (1 - row..SIZE - 2 + row).map { along ->
                    val away = if (x + y > 0) SIZE - 1 + row else -row
                    if (x != 0) boss.translate(away, along) else boss.translate(along, away)
                }
            }
        }
    }

    /**
     * Returns the south western tiles of up to [count] hounds on [floor], which neither stand in each other nor in him.
     */
    fun hounds(boss: Position, floor: Set<Position>, count: Int, random: Random): List<Position> {
        val middle = middle(boss)
        val places = floor.filter { place ->
            place.isWithinDistance(middle, HOUND_REACH) && floor.containsAll(square(place, HOUND_SIZE)) &&
                boss.computeFootprintDistance(place, SIZE, HOUND_SIZE) > 0
        }.shuffled(random)
        val chosen = ArrayList<Position>()
        for (place in places) {
            if (chosen.size == count) break
            if (chosen.none { it.computeFootprintDistance(place, HOUND_SIZE, HOUND_SIZE) == 0 }) chosen += place
        }
        return chosen
    }

    /**
     * Whether [target] is next to the boss at [boss] or below him.
     */
    fun isNear(boss: Position, target: Position): Boolean =
        boss.z == target.z && boss.computeFootprintDistance(target, SIZE, 1) <= 1

    private fun side(offset: Int) = if (offset < 0) -1 else if (offset >= SIZE) 1 else 0

    private fun square(corner: Position, size: Int): Set<Position> =
        (0 until size).flatMapTo(HashSet()) { x -> (0 until size).map { y -> corner.translate(x, y) } }

    private fun around(centre: Position, reach: Int): List<Position> =
        (-reach..reach).flatMap { x -> (-reach..reach).map { y -> centre.translate(x, y) } }
}
