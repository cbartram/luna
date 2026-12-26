package game.combat.npcHooks.scurrius

import api.predef.*
import api.predef.ext.*
import game.obj.entrances.ScurriusLair
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.combat.damage.CombatDamageType
import io.luna.util.parser.impl.ImportedNpcs
import java.util.Random

/**
 * Scurrius, the rat king in the lair at the end of the Varrock Sewers.
 *
 * He fights in three phases. Until he is down to [HUNGRY_PERCENT] of his hitpoints he swipes with his tail and makes
 * bricks fall now and then. Below that he goes to a pile of food again and again, where he heals and attacks from afar.
 * From [RAGE_PERCENT] on he stays in the middle of the lair and only attacks from afar, faster than before.
 *
 * He is meant as a first boss, whom three bots of about level 50 beat together and one of about level 65 alone. So he has
 * the phases, the attacks and the defence of the Old School Wiki's version for one player, but grows with the number of
 * players ([Strength]), hits less hard, and gives twice the experience. How often he eats, calls rats and stomps comes from
 * a simulation of such fights.
 *
 * @author cbartram
 */
object Scurrius {

    /**
     * The one of the shared lair in the Old School game, which has a weaker one for private lairs.
     */
    val ID = ImportedNpcs.npc(7221)

    /**
     * The giant rats that he calls.
     */
    val RAT = ImportedNpcs.npc(7223)

    const val HUNGRY_PERCENT = 80
    const val RAGE_PERCENT = 30

    /**
     * How strong he is against some number of players. He gets stronger when more of them come in, and never weaker until
     * the lair has been empty or he is back from his death.
     *
     * @property players The number of players from which on he is this strong.
     * @property attack His Attack level, which decides how often his tail hits.
     * @property tail The highest hit of his tail.
     * @property bolt The highest hit of his bolts.
     * @property fur The highest hit of his fur.
     * @property rats How many rats he calls at once.
     */
    enum class Strength(val players: Int, val hitpoints: Int, val attack: Int, val tail: Int, val bolt: Int,
                        val fur: Int, val rats: Int) {
        ALONE(1, 500, 20, 6, 6, 6, 2),
        PAIR(2, 750, 30, 7, 7, 7, 3),
        GROUP(3, 1000, 40, 8, 8, 8, 4);

        companion object {

            /**
             * Returns how strong he is against [players] players.
             */
            fun of(players: Int): Strength = values().lastOrNull { players >= it.players } ?: ALONE
        }
    }

    /**
     * What a player takes who still stands where a brick comes down. No prayer helps against it.
     */
    val BRICK_DAMAGE = 12..18

    /**
     * The bricks that fall on random tiles, besides the one on every player.
     */
    const val RANDOM_BRICKS = 10

    /**
     * Ticks between the shadow of a brick and the brick itself, as the graphic shows it.
     */
    const val BRICK_TICKS = 6

    /**
     * How often he bites while he is at a pile. He heals with every second bite.
     */
    const val BITES = 10

    /**
     * What each player in the lair makes him heal with a bite.
     */
    val HEALS = listOf(5, 10)

    /**
     * He does not call for more rats while that would make more than this many calls.
     */
    const val MOST_CALLS_ALIVE = 3

    /**
     * How often he calls for rats once he rages.
     */
    const val RAGE_CALLS = 12

    const val RAT_MAX_HIT = 4

    /**
     * What a rat can hit through Protect from Melee, which stops three quarters of it.
     */
    const val RAT_MAX_HIT_PRAYER = 1

    /**
     * What damage to him is worth in experience, compared with other monsters.
     */
    const val EXPERIENCE = 2.0

    /**
     * Where he stands in the middle of the lair. Places of his are the south western of his nine tiles.
     */
    val MIDDLE = Position(3297, 9866)

    /**
     * A pile of food.
     *
     * @property place Where he stands to eat.
     * @property food The tile he looks at.
     */
    enum class FoodPile(val place: Position, val food: Position) {
        NORTH(Position(3297, 9873), Position(3298, 9877)),
        EAST(Position(3304, 9866), Position(3308, 9867)),
        SOUTH(Position(3297, 9860), Position(3298, 9858))
    }

    /**
     * The tiles that make up the floor of the lair.
     */
    val FLOOR: List<Position> = (3291..3306).flatMap { x -> (9860..9875).map { y -> Position(x, y) } }

    /**
     * Ticks between two looks at whether his rats still have company.
     */
    private const val RAT_CHECK_TICKS = 10

    private val fights = HashMap<Npc, ScurriusFight>()
    private val rats = ArrayList<Npc>()

    /**
     * Whether something looks after [rats] already.
     */
    private var watchingRats = false

    /**
     * Returns the fight of the present life of [boss], which starts with the first call.
     */
    fun fight(boss: Npc): ScurriusFight {
        val current = fights[boss]
        if (current != null && !current.isOver()) return current
        current?.rise()
        val fight = ScurriusFight(boss)
        fights[boss] = fight
        boss.world.schedule(1) { task ->
            if (fights[boss] !== fight) {
                task.cancel()
            } else if (!fight.process()) {
                fights.remove(boss)
                task.cancel()
            }
        }
        return fight
    }

    /**
     * Returns the style of what [boss] last sent at somebody, as every player can see, or melee while he uses his tail.
     */
    fun style(boss: Npc): CombatDamageType = fights[boss]?.style ?: CombatDamageType.MELEE

    /**
     * Returns the tiles that bricks are about to fall on.
     */
    fun shadows(): Set<Position> = fights.values.flatMapTo(HashSet()) { it.shadows() }

    /**
     * Returns the places of his living rats.
     */
    fun ratPlaces(): List<Position> {
        rats.removeIf { !it.isAlive || it.state != EntityState.ACTIVE }
        return rats.map { it.position }
    }

    /**
     * Puts [rat] into the lair, where it stays until it is dead or alone. It can outlive him.
     *
     * @return `false` if the world is full.
     */
    fun addRat(rat: Npc): Boolean {
        if (!rat.world.npcs.add(rat)) return false
        rats += rat
        if (!watchingRats) {
            watchingRats = true
            rat.world.schedule(RAT_CHECK_TICKS) { task ->
                if (ratPlaces().isNotEmpty() && players().isEmpty()) {
                    rats.forEach { it.world.npcs.remove(it) }
                    rats.clear()
                }
                if (rats.isEmpty()) {
                    watchingRats = false
                    task.cancel()
                }
            }
        }
        return true
    }

    /**
     * Returns the living players in the lair.
     */
    fun players(): List<Player> = world.players.filter { isInside(it) }

    /**
     * Whether [player] is alive and in the lair.
     */
    fun isInside(player: Player) =
        player.isAlive && player.state == EntityState.ACTIVE && player.position in ScurriusLair.AREA

    /**
     * Returns how much one bite heals with [players] in the lair.
     */
    fun heal(players: Int, random: Random): Int = HEALS[random.nextInt(HEALS.size)] * players

    /**
     * Returns the pile he goes to from [position], which usually is the nearest one.
     */
    fun nextPile(position: Position, random: Random): FoodPile {
        val piles = FoodPile.values().sortedBy { it.place.computeLongestDistance(position) }
        return if (random.nextInt(3) > 0) piles.first() else piles.drop(1).random(random)
    }

    /**
     * Returns the tiles that bricks fall on when he stomps: those of all [players], and random ones.
     */
    fun brickTiles(players: List<Position>, random: Random): Set<Position> {
        val tiles = players.toMutableSet()
        tiles += FLOOR.filter { it !in tiles }.shuffled(random).take(RANDOM_BRICKS)
        return tiles
    }

    /**
     * Returns the south western tiles of up to [count] new rats, which stand neither in each other, nor in the [living]
     * ones, nor in the 3x3 tiles at [boss].
     */
    fun ratTiles(boss: Position, living: List<Position>, count: Int, random: Random): List<Position> {
        val chosen = ArrayList<Position>()
        // A rat has 2x2 tiles, so it does not fit into the last row and column.
        for (tile in FLOOR.filter { it.x < 3306 && it.y < 9875 }.shuffled(random)) {
            if (chosen.size == count) break
            if (boss.computeFootprintDistance(tile, 3, 2) > 0 &&
                (living + chosen).none { it.computeFootprintDistance(tile, 2, 2) == 0 }) {
                chosen += tile
            }
        }
        return chosen
    }

    private fun <T> List<T>.random(random: Random) = this[random.nextInt(size)]
}
