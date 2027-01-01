package game.bot.scripts.combat

import api.bot.action.PkClanPolicy
import api.predef.*
import game.bot.scripts.combat.npc.LairTrips
import game.content.wildernessLairs.WildernessLair
import game.content.wildernessLairs.WildernessLairs
import io.luna.game.model.Position
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.bot.Bot
import java.util.Collections
import java.util.IdentityHashMap

/**
 * One visit of player killers to a Wilderness lair: a single one, or a clan with its allies. They meet in front of the
 * door, go in together and look for whoever is there, or wait on the way out at [ambush].
 *
 * @property lair The lair whose visitors they are after.
 * @property isClan Whether several of them go together.
 * @property ambush Where they wait for people who leave, or `null` if they go into the lair.
 * @property startedAt When they set out, in milliseconds.
 * @author cbartram
 */
internal class LairRaid(val lair: WildernessLair, members: Collection<Bot>, val isClan: Boolean, val ambush: Position?,
                        val startedAt: Long) {

    /**
     * What the raiders are doing.
     *
     * @author cbartram
     */
    enum class Phase { GATHERING, RAIDING }

    companion object {

        /** How close raiders get to where they are going, in tiles. */
        const val NEAR = 3

        /** How far from the meeting place and the ambush raiders still hunt, in tiles. */
        private const val REACH = 16

        /**
         * The places where raiders of [lair] wait for people who leave it. A clan stays in the Escape Caves, where several
         * can attack at a time.
         */
        fun ambushes(lair: WildernessLair, clan: Boolean): List<Position> = when {
            lair !in WildernessLair.LARGE -> if (clan) emptyList() else doors(lair)
            clan -> WildernessLairs.ESCAPE_POINTS
            else -> WildernessLairs.ESCAPE_POINTS + doors(WildernessLair.ESCAPE_CAVES)
        }

        /**
         * Where raiders of [lair] who wait at [ambush], or go in if that is `null`, meet first.
         */
        fun meeting(lair: WildernessLair, ambush: Position?): Position = when {
            ambush == null -> lair.outside
            ambush in WildernessLair.ESCAPE_CAVES.area -> WildernessLair.ESCAPE_CAVES.outside
            else -> ambush
        }

        private fun doors(lair: WildernessLair) = WildernessLairs.EXITS.filter { it.lair == lair }.map { it.to }
    }

    /** The raiders who are still taking part. */
    val members: MutableSet<Bot> = Collections.newSetFromMap(IdentityHashMap<Bot, Boolean>()).apply { addAll(members) }

    var phase = Phase.GATHERING

    /** When they went in, and when the first of them was there. */
    var enteredAt = 0L
    var arrivedAt: Long? = null

    var kills = 0
    var losses = 0

    private val inside = LairTrips.ZONES.entries.first { it.value == lair }.key.inside

    /** Where they wait for each other. */
    val meeting: Position = meeting(lair, ambush)

    /** The lair whose door they go through, or `null` if they stay on the surface. */
    val entrance: WildernessLair?
        get() = if (ambush == null) lair else WildernessLair.at(ambush)

    /**
     * Where the raiders go now: to the meeting place, to the ambush, or to somebody in the lair.
     */
    fun goal(): Position = when {
        phase == Phase.GATHERING -> meeting
        ambush != null -> ambush
        else -> prey() ?: inside
    }

    private fun prey(): Position? = world.players.filter { it !in members && it.isAlive && it.position in lair.area }
        .minByOrNull { it.position.computeLongestDistance(inside) }?.position

    /**
     * Whether raiders hunt at [position].
     */
    fun covers(position: Position): Boolean = position in lair.area ||
        lair in WildernessLair.LARGE && position in WildernessLair.ESCAPE_CAVES.area ||
        isNear(position, meeting, REACH) || ambush != null && isNear(position, ambush, REACH)

    /**
     * Whether [raider] waits at the meeting place.
     */
    fun isAtMeeting(raider: Player): Boolean = isNear(raider.position, meeting, PkClanPolicy.GROUP_RADIUS)

    /**
     * Whether [raider] is where the raid takes place.
     */
    fun isThere(raider: Player): Boolean =
        if (ambush != null) isNear(raider.position, ambush, REACH) else raider.position in lair.area

    fun isNear(from: Position, to: Position, distance: Int = NEAR): Boolean =
        from.z == to.z && from.computeLongestDistance(to) <= distance

    override fun toString(): String {
        val who = if (isClan) "a clan of ${members.size}" else members.firstOrNull()?.username ?: "nobody"
        return "$who, ${if (ambush == null) "into ${lair.title}" else "in ambush for ${lair.title} at $ambush"}"
    }
}
