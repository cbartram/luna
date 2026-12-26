package api.bot.boss

import api.bot.isRealBot
import api.bot.social.BotFriendships
import api.bot.zone.SubZone
import io.luna.game.model.EntityState
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.bot.Bot

/**
 * Temporary recruitment and travel ownership of bots. Every operation belongs to the game thread; native
 * preparation, movement and combat remain with each member's script. Arrival releases that member immediately.
 *
 * A party is hosted by one of its bots, or led by a player who called a [PlayerBossGroup] together. Only bots are
 * members. A party that a player leads sets off when the player says so, and its members follow the player.
 *
 * @author lare96
 */
object BossOutings {
    const val RECRUITMENT_MILLIS = 8 * 60_000L
    const val JOIN_GRACE_MILLIS = 8 * 60_000L
    const val MAX_RECRUITMENT_MILLIS = 20 * 60_000L
    const val ARRIVAL_GRACE_MILLIS = 3 * 60_000L
    const val STRAGGLER_MILLIS = 60_000L
    const val CALL_HOLD_MILLIS = 2 * 60_000L
    const val TRAVEL_MILLIS = 10 * 60_000L
    const val FORMATION_DISTANCE = 12
    const val REJOIN_DISTANCE = 48
    const val MEETING_DISTANCE = 8

    internal var clock: () -> Long = System::currentTimeMillis
    private val memberships = HashMap<Bot, Member>()
    private val advertised = ArrayList<Session>()

    /**
     * Only recruiting and travelling members retain temporary ally identity.
     *
     * @author lare96
     */
    enum class Phase { RECRUITING, TRAVELLING }

    /**
     * One identity-stable membership; a late script cleanup cannot remove a replacement membership.
     *
     * @author lare96
     */
    class Member internal constructor(val bot: Bot, val session: Session) {
        val target: BossTarget get() = session.target
        val phase: Phase get() = session.phase
        var prepared = false
            internal set

        /**
         * Whether the bot joined without enough food, and buys it before it packs.
         */
        var shopping = false
            internal set

        /**
         * Whether the bot has packed and is on its way to the meeting place.
         */
        var packed = false
            internal set
    }

    /**
     * A finite recruitment lease followed by a train. Expected arrivals reduce the train's required headcount;
     * an unexpected loss or separated link pauses departure until its single recovery deadline expires.
     * Each recruit extends the lease by [JOIN_GRACE_MILLIS], and each member reaching the meeting bank by
     * [ARRIVAL_GRACE_MILLIS], so a member called from across the world has time to prepare and walk there, but
     * never past [MAX_RECRUITMENT_MILLIS] after the session opened. A party that a player leads has all of that time.
     *
     * @property host The bot that opened the party, or the player who leads it.
     * @property size How many bots the party takes, with its host if that is one.
     * @property group The group of the player who leads the party, or `null` if a bot hosts it.
     * @author lare96
     */
    class Session internal constructor(val host: Player, val target: BossTarget, val place: BossMeetingPlace,
                                       val opened: Long, val size: Int = target.companions + 1,
                                       val group: PlayerBossGroup? = null) {
        var deadline = opened + if (group == null) RECRUITMENT_MILLIS else MAX_RECRUITMENT_MILLIS
            internal set
        internal val roster = ArrayList<Member>()
        internal var closed = false
        internal var hostArrived = false
        internal var departureSize = 0
        internal val arrived = ArrayList<Bot>()
        internal val arrivals: Int get() = arrived.size
        internal var holdUntil = 0L
        internal var separatedAt: Long? = null
        var travelDeadline: Long? = null
            internal set
        var phase = Phase.RECRUITING
            internal set
        val members: List<Member> get() = roster.toList()

        internal val openSlots: Int get() = (size - roster.size).coerceAtLeast(0)

        /**
         * The first remaining member leads after the host has already reached the boss.
         */
        fun leader(): Bot? = roster.firstOrNull()?.bot
    }

    /**
     * Finds an eligible advertisement at this meeting bank before creating another, the one with the most friends of
     * the bot first. Only the listener's dislike of the host gates joining; humans and permanent clan assignments never
     * supply membership.
     */
    fun joinOrCreate(bot: Bot, target: BossTarget, bank: SubZone): Member? {
        if (!active(bot)) return null
        member(bot)?.let { return it.takeIf { it.target == target && it.session.place.bank == bank } }
        val candidates = advertised.filter { it.target == target && it.place.bank == bank }
        candidates.forEach(::refresh)
        val session = candidates.filter { canRecruit(it, bot) }.maxByOrNull { friendsIn(it, bot) }
            ?: Session(bot, target, BossMeetingPlace.of(bank), clock()).also { advertised += it }
        return add(bot, session)
    }

    /**
     * Opens the party of a player, which bots join like any other.
     */
    internal fun open(leader: Player, group: PlayerBossGroup): Session =
        Session(leader, group.target, group.place, clock(), group.size, group).also { advertised += it }

    /**
     * Sends the party of a player on its way with the bots it has. Those that have not reached the meeting place yet
     * catch up.
     *
     * @return `false` if the party is over, on its way already or has no members.
     */
    internal fun setOff(session: Session): Boolean {
        refresh(session)
        if (session.closed || session.phase != Phase.RECRUITING || session.roster.isEmpty()) return false
        depart(session)
        return true
    }

    /**
     * Ends the party of a player, whatever it was doing.
     */
    internal fun disband(session: Session) = close(session)

    /**
     * Whether [bot] could join [session] now. Cheap, so callers ask before checking the bot's supplies.
     */
    internal fun canJoin(bot: Bot, session: Session): Boolean {
        refresh(session)
        return active(bot) && member(bot) == null && canRecruit(session, bot)
    }

    /**
     * Joins an open session that called this bot from anywhere in the world, provided it still has room.
     */
    internal fun join(bot: Bot, session: Session): Member? = if (canJoin(bot, session)) add(bot, session) else null

    /**
     * Every session that is still recruiting, revalidated first, those of players first and then the oldest. With
     * [withRoom] only those that can take another member; without it also full ones still gathering at their meeting
     * place.
     */
    internal fun recruiting(withRoom: Boolean = true): List<Session> {
        val sessions = advertised.toList()
        sessions.forEach(::refresh)
        return sessions.filter { !it.closed && it.phase == Phase.RECRUITING && (!withRoom || it.openSlots > 0) }
            .sortedWith(compareBy({ it.group == null }, { it.opened }))
    }

    private fun canRecruit(session: Session, bot: Bot): Boolean =
        !session.closed && session.phase == Phase.RECRUITING && session.openSlots > 0 &&
            !bot.preferences.dislikesPlayer(session.host.username)

    /**
     * How many friends of [bot] are in a party, with the player who leads it.
     */
    internal fun friendsIn(session: Session, bot: Bot): Int =
        session.roster.count { BotFriendships.areFriends(bot, it.bot) } +
            if (session.group != null && BotFriendships.areFriends(bot, session.host)) 1 else 0

    private fun add(bot: Bot, session: Session): Member {
        if (session.roster.isNotEmpty()) extend(session, JOIN_GRACE_MILLIS)
        return Member(bot, session).also {
            session.roster += it
            memberships[bot] = it
            session.group?.enlist(it)
        }
    }

    private fun extend(session: Session, grace: Long) {
        val extended = minOf(clock() + grace, session.opened + MAX_RECRUITMENT_MILLIS)
        session.deadline = maxOf(session.deadline, extended)
    }

    /**
     * Revalidates only this member's finite group rather than polling the world population.
     */
    fun member(bot: Bot): Member? {
        val membership = memberships[bot] ?: return null
        refresh(membership.session)
        return memberships[bot]?.takeIf { it === membership }
    }

    /**
     * The last known membership of a bot, for code that only observes. Unlike [member] it never ends an overdue group.
     */
    internal fun peek(bot: Bot): Member? = memberships[bot]

    /**
     * Records completed native banking and equipment preparation. Physical arrival is checked separately,
     * so a prepared bot still travelling to the meeting bank cannot count toward departure.
     */
    fun markPrepared(bot: Bot): Boolean {
        val membership = member(bot) ?: return false
        val session = membership.session
        if (!membership.prepared && session.phase == Phase.RECRUITING) {
            extend(session, ARRIVAL_GRACE_MILLIS)
        }
        membership.prepared = true
        refresh(membership.session)
        return memberships[bot] === membership
    }

    /**
     * Keeps a party at its bank for [CALL_HOLD_MILLIS] after its host first called players from across the world, even
     * when it is complete, so that they can get there. The hold always ends before the lease does.
     */
    internal fun holdForPlayers(session: Session) {
        if (session.holdUntil != 0L) return
        extend(session, ARRIVAL_GRACE_MILLIS)
        session.holdUntil = minOf(clock() + CALL_HOLD_MILLIS, session.deadline - STRAGGLER_MILLIS)
    }

    /**
     * Reports native preparation without giving an unprepared participant a place in the departure quorum.
     */
    fun prepared(bot: Bot): Boolean = member(bot)?.prepared == true

    /**
     * Leaders wait while this is false; followers may still close gaps or execute native crossing legs.
     */
    fun canTravel(bot: Bot): Boolean {
        val membership = member(bot) ?: return false
        return membership.phase == Phase.TRAVELLING && membership.session.separatedAt == null
    }

    /**
     * Whether a bot is on the way to a boss with its party. A party runs past monsters, since a member that stops for
     * one is left behind.
     */
    @JvmStatic
    fun travelling(bot: Bot): Boolean = member(bot)?.phase == Phase.TRAVELLING

    /**
     * Supplies the previous remaining bot in the original join order, preserving a train rather than a fan. The train of
     * a player is made up of the bots near the player, and any other member heads for the player. `null` for a bot that
     * finds its own way, which is the first one of a party of bots and everybody whose player gives no lead.
     */
    fun predecessor(bot: Bot): Player? {
        val membership = member(bot) ?: return null
        val roster = membership.session.roster
        val index = roster.indexOf(membership)
        val group = membership.session.group ?: return roster.getOrNull(index - 1)?.bot
        val leader = group.guide ?: return null
        return roster.take(index).lastOrNull { near(it.bot, leader) && near(it.bot, bot) }?.bot ?: leader
    }

    private fun near(first: Player, second: Player): Boolean = first.position.z == second.position.z &&
        first.position.computeLongestDistance(second.position) <= FORMATION_DISTANCE

    /**
     * Clears this member's group protection before its independent boss or banking behavior starts. Those who made it
     * there together remember each other for it.
     */
    fun arrived(bot: Bot) {
        val membership = member(bot) ?: return
        val session = membership.session
        if (session.phase != Phase.TRAVELLING) return
        if (bot === session.host) session.hostArrived = true
        session.arrived.forEach { BotFriendships.teamed(bot, it) }
        session.group?.leader?.let { BotFriendships.teamed(bot, it) }
        session.arrived += bot
        remove(membership)
        if (session.roster.isEmpty()) close(session) else refresh(session)
    }

    /**
     * Cancels the current membership. Host loss ends recruitment/travel; other unexpected travel losses
     * retain a bounded recovery period. Callers holding an old token should use the token overload.
     */
    fun cancel(bot: Bot) {
        memberships[bot]?.let(::cancel)
    }

    /**
     * Identity-safe cancellation cannot erase a newly selected outing after an old coroutine finishes.
     */
    fun cancel(member: Member) {
        if (memberships[member.bot] !== member) return
        val session = member.session
        if (member.bot === session.host && !session.hostArrived) close(session)
        else {
            remove(member)
            if (deserted(session)) close(session) else refresh(session)
        }
    }

    /**
     * Real humans, arrivals and stale memberships cannot be perceived as temporary outing allies.
     */
    @JvmStatic
    fun allies(first: Mob, second: Mob): Boolean {
        if (!first.isRealBot() || !second.isRealBot() || first === second) return false
        val one = member(first) ?: return false
        val two = member(second) ?: return false
        return one.session === two.session
    }

    /**
     * Identifies temporary Wilderness parties without relying on cape disguises or permanent PK preferences.
     */
    @JvmStatic
    fun isWildernessMember(bot: Bot): Boolean = member(bot)?.target in
        setOf(BossTarget.KBD, BossTarget.CHAOS_ELEMENTAL)

    private fun active(bot: Bot): Boolean = bot.isRealBot() && bot.state == EntityState.ACTIVE && bot.isAlive

    /**
     * Whether nobody is left in a party. That of a player waits for others while it gathers.
     */
    private fun deserted(session: Session): Boolean = session.roster.isEmpty() &&
        (session.group == null || session.phase != Phase.RECRUITING)

    private fun hostLost(session: Session): Boolean {
        val host = session.host as? Bot ?: return false
        return session.group == null && !session.hostArrived && !active(host)
    }

    private fun depart(session: Session) {
        session.phase = Phase.TRAVELLING
        session.departureSize = session.roster.size
        session.travelDeadline = clock() + TRAVEL_MILLIS
        advertised -= session
    }

    private fun refresh(session: Session) {
        if (session.closed) return
        val now = clock()
        if (hostLost(session) ||
            session.phase == Phase.RECRUITING && now >= session.deadline ||
            session.travelDeadline?.let { now >= it } == true) {
            close(session); return
        }
        session.roster.toList().filter { !active(it.bot) }.forEach(::remove)
        if (deserted(session)) { close(session); return }
        // A player decides when to set off, and nobody has to stay in formation behind one.
        if (session.group != null) return
        if (session.phase == Phase.RECRUITING) {
            if (session.openSlots > 0 || now < session.holdUntil || session.roster.any {
                    !it.prepared || !session.place.area.contains(it.bot.position) ||
                        !it.bot.isWithinDistance(session.host, MEETING_DISTANCE)
                }) return
            depart(session)
        }
        val separated = session.roster.size < session.departureSize - session.arrivals ||
            session.roster.zipWithNext().any { (first, second) ->
                !first.bot.isWithinDistance(second.bot, FORMATION_DISTANCE)
            }
        if (!separated) session.separatedAt = null
        else {
            val since = session.separatedAt ?: now.also { session.separatedAt = it }
            if (now - since >= STRAGGLER_MILLIS) close(session)
        }
    }

    private fun remove(member: Member) {
        if (memberships[member.bot] === member) memberships.remove(member.bot)
        member.session.roster.remove(member)
        BossOutingDefence.forget(member.bot)
    }

    private fun close(session: Session) {
        if (session.closed) return
        session.closed = true
        session.roster.toList().forEach(::remove)
        advertised -= session
    }

    internal fun clear() {
        (memberships.values.map { it.session } + advertised).distinct().forEach(::close)
    }
}
