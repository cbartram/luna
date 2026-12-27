package api.bot.boss

import engine.bot.coordinator.PkCoverage
import engine.controllers.WildernessLocatableController.levelAt
import game.bot.scripts.NpcCombatScript
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.bot.Bot

/**
 * A group of bots that a player called together for a boss. Unlike the [BossOutings.Session] that brings the bots there,
 * it lasts through the fight and the bank trips in between, until the last bot has ended its trip.
 *
 * @property target The boss.
 * @property place Where the group gathers.
 * @property size How many bots the player asked for.
 * @author cbartram
 */
class PlayerBossGroup internal constructor(leader: Player, val target: BossTarget, val place: BossMeetingPlace,
                                           val size: Int) {
    /**
     * What a member is doing, as far as the player cares.
     */
    enum class Status { PREPARING, COMING, WAITING, TRAVELLING, FIGHTING, RESTOCKING }

    /**
     * The player who leads the group, or `null` once that player left it.
     */
    var leader: Player? = leader
        internal set

    /**
     * The player to follow, or `null` while there is none. Nobody follows a player into the Wilderness or right up to it,
     * because the player could attack the bots there and take their gear.
     */
    internal val guide: Player? get() =
        leader?.takeIf { it.state == EntityState.ACTIVE && !nearWilderness(it.position, WILDERNESS_MARGIN) }

    /**
     * Whether the player sent everybody home.
     */
    var disbanded = false
        internal set

    internal val session: BossOutings.Session = BossOutings.open(leader, this)
    private val enlisted = ArrayList<BossOutings.Member>()

    /**
     * The members that the player has been told about, and whether that includes their arrival at the meeting place.
     */
    internal val announced = LinkedHashMap<BossOutings.Member, Boolean>()

    /**
     * Whether the player has been told that everybody is there.
     */
    internal var announcedComplete = false

    /**
     * Whether the player has been out of the boss's lair since calling the group.
     */
    internal var leaderWasOutside = false

    /**
     * The bots that found no way to the meeting place.
     */
    internal val lost = HashSet<Bot>()

    /**
     * Whether the group is on its way to the boss or already there.
     */
    val started: Boolean get() = session.phase != BossOutings.Phase.RECRUITING

    /**
     * Whether the group still gathers at its meeting place.
     */
    val gathering: Boolean get() = !started && !session.closed

    /**
     * The bots that are still on this trip, in the order in which they joined.
     */
    val members: List<BossOutings.Member> get() = enlisted.filter(::onTrip)

    /**
     * Whether any bot ever answered the call.
     */
    internal val everJoined: Boolean get() = enlisted.isNotEmpty()

    internal fun enlist(member: BossOutings.Member) {
        enlisted += member
    }

    /**
     * Returns what [member] is doing right now.
     */
    fun statusOf(member: BossOutings.Member): Status = when {
        target.zone.area.contains(member.bot.position) -> Status.FIGHTING
        BossOutings.peek(member.bot) !== member -> Status.RESTOCKING
        started -> Status.TRAVELLING
        member.prepared -> Status.WAITING
        member.packed -> Status.COMING
        else -> Status.PREPARING
    }

    private fun onTrip(member: BossOutings.Member): Boolean =
        BossOutings.peek(member.bot) === member || PkCoverage.online(member.bot) && tripOf(member.bot, member) != null

    private fun tripOf(bot: Bot, member: BossOutings.Member): NpcCombatScript? =
        bot.scriptStack.scripts.filterIsInstance<NpcCombatScript>()
            .firstOrNull { it.outingMembership === member && !it.isFinished() && !it.isTerminated() }

    companion object {
        /**
         * How far from the Wilderness bots stop following, which is more than they run before they notice.
         */
        private const val WILDERNESS_MARGIN = 5

        /**
         * How far north of the last tile before the Wilderness Ditch the Wilderness begins.
         */
        private const val DITCH_TO_WILDERNESS = 6

        /**
         * Whether [position] is in the Wilderness or at most [tiles] south of it, not counting the ditch and the safe
         * ground behind it.
         */
        internal fun nearWilderness(position: Position, tiles: Int): Boolean =
            levelAt(position) > 0 || levelAt(position.translate(0, tiles + DITCH_TO_WILDERNESS)) > 0
    }
}
