package api.bot.boss

import api.bot.boss.PlayerBossGroup.Status
import api.bot.isRealBot
import game.obj.entrances.ScurriusLair
import io.luna.game.model.EntityState
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.bot.Bot
import java.util.IdentityHashMap

/**
 * The groups that players call together to fight a boss with bots. The player chooses the boss, the number of bots and
 * the meeting place. [BossCalls] then asks bots with the levels and the gear for it, as it does for a party of bots.
 * Those that come buy food if they have too little, pack at their bank and walk to the meeting place. There they wait
 * until the player sets off, and follow. In the lair each of them fights, restocks and comes back on its own, so the
 * fight goes on when the player leaves.
 *
 * Everything here runs on the game thread.
 *
 * @author cbartram
 */
object PlayerBossGroups {
    /**
     * The most bots that one player can call.
     */
    const val MAX_SIZE = 5

    /**
     * How long a player waits before calling the next group, once bots have joined one. It keeps players from pulling
     * bots out of what they do over and over.
     */
    const val CALL_SPACING_MILLIS = 2 * 60_000L

    /**
     * How many bots have to find no way to a meeting place before it counts as out of reach.
     */
    private const val MOST_LOST = 2

    /**
     * The bosses that players can call a group for, with the meeting place right outside of their lair. It is `null` for a
     * lair in the Wilderness, where nobody should stand and wait.
     */
    private val entrances: Map<BossTarget, BossMeetingPlace?> = mapOf(
        BossTarget.SCURRIUS to BossMeetingPlace.around(ScurriusLair.OUTSIDE, "the bars of Scurrius' lair"),
        BossTarget.VETION to null,
        BossTarget.CALLISTO to null,
        BossTarget.VENENATIS to null)

    val targets: List<BossTarget> = entrances.keys.toList()

    private val groups = IdentityHashMap<Player, PlayerBossGroup>()

    /**
     * When each player can call the next group, by username, so that logging out does not end the wait.
     */
    private val nextCallAt = HashMap<String, Long>()

    /**
     * Returns the group that [player] leads.
     */
    fun of(player: Player): PlayerBossGroup? = groups[player]

    /**
     * Returns the meeting place right outside of the lair of [target], or `null` if that is in the Wilderness.
     */
    fun entrance(target: BossTarget): BossMeetingPlace? = entrances.getValue(target)

    /**
     * Returns how many bots a player can call for [target]. Bots never count on a player, so for a boss that none of them
     * fights alone they have to be enough by themselves.
     */
    fun sizes(target: BossTarget): IntRange = (if (target.soloReadiness != null) 1 else target.companions)..MAX_SIZE

    /**
     * Returns the meeting place where [player] stands, or `null` if bots would not come there, which is the lair of a
     * boss and the Wilderness with the last steps before it.
     */
    fun here(player: Player): BossMeetingPlace? {
        val position = player.position
        val danger = targets.any { it.zone.area.contains(position) } ||
            PlayerBossGroup.nearWilderness(position, BossMeetingPlace.RADIUS)
        return if (danger) null else BossMeetingPlace.around(position, "the place you chose")
    }

    /**
     * Returns how many seconds [player] still has to wait before calling another group.
     */
    fun secondsToWait(player: Player): Int =
        (((nextCallAt[player.username] ?: 0L) - BossOutings.clock()).coerceAtLeast(0) + 999).toInt() / 1000

    /**
     * Calls [size] bots to [place] to fight [target] with [player], who can only lead one group at a time.
     *
     * @return The new group, or `null` if the player leads one already or has to wait ([secondsToWait]).
     */
    fun create(player: Player, target: BossTarget, size: Int, place: BossMeetingPlace): PlayerBossGroup? {
        require(target in targets) { "Players can't lead a group to $target." }
        require(size in sizes(target)) { "A group of $size bots is not allowed for $target." }
        if (player.isRealBot() || player in groups || secondsToWait(player) > 0) return null
        return PlayerBossGroup(player, target, place, size).also { groups[player] = it }
    }

    /**
     * Leads the group of [player] to the boss, with the bots that have joined so far.
     *
     * @return `false` if there is no group that could set off.
     */
    fun setOff(player: Player): Boolean {
        val group = groups[player] ?: return false
        if (!BossOutings.setOff(group.session)) return false
        val late = group.members.count { !it.prepared }
        player.sendMessage("Your group follows you to ${group.target.displayName}.")
        if (late > 0) player.sendMessage("${bots(late)} not ready yet and will catch up.")
        return true
    }

    /**
     * Takes [player] out of the group. Bots that are on their way or in the fight carry on without the player, and those
     * that still gather go home.
     */
    fun leave(player: Player) {
        val group = groups[player] ?: return
        if (group.started) release(player, group) else disband(player)
    }

    /**
     * Sends the whole group of [player] home. Its bots can join another group as soon as they are out.
     */
    fun disband(player: Player) {
        val group = groups[player] ?: return
        val members = group.members
        group.disbanded = true
        BossOutings.disband(group.session)
        members.forEach { BossCalls.released(it.bot, group.target) }
        release(player, group, members)
    }

    private fun release(player: Player, group: PlayerBossGroup, members: List<BossOutings.Member> = group.members) {
        members.map { it.bot }.filter { near(it, player) }.randomOrNull()?.let {
            BossOutingSpeechPool.say(it, BossOutingSpeechPool.Speech.FAREWELL, player, group.target)
        }
        group.leader = null
        forget(player, group)
    }

    private fun forget(player: Player, group: PlayerBossGroup) {
        groups.remove(player)
        val now = BossOutings.clock()
        nextCallAt.values.removeIf { it <= now }
        if (group.everJoined) nextCallAt[player.username] = now + CALL_SPACING_MILLIS
    }

    /**
     * Tells every player what changed in the group since the last review, sets off with those who went into the lair
     * without a word, and forgets groups that are over.
     */
    fun review() {
        for ((player, group) in groups.toMap()) {
            if (player.state != EntityState.ACTIVE) {
                leave(player)
                continue
            }
            if (!group.target.zone.area.contains(player.position)) group.leaderWasOutside = true
            else if (group.gathering && group.leaderWasOutside) setOff(player)
            announce(player, group)
            if (group.gathering && group.lost.size >= MOST_LOST && group.place.bank == null &&
                group.members.none { it.prepared }) {
                player.sendMessage("Nobody finds a way to ${group.place.name}. Your group breaks up.")
                disband(player)
                continue
            }
            if (group.members.isEmpty() && !group.gathering) {
                player.sendMessage(if (group.started) "Nobody is left in your group."
                    else "Your group has waited long enough and breaks up.")
                forget(player, group)
            }
        }
    }

    private fun announce(player: Player, group: PlayerBossGroup) {
        val known = group.announced
        val members = group.members
        for (member in known.keys.filter { it !in members }) {
            known.remove(member)
            group.announcedComplete = false
            player.sendMessage("${member.bot.username} has left your group.")
        }
        for (member in members) {
            val bot = member.bot
            if (member !in known) {
                known[member] = false
                val next = if (member.shopping) "buys food first" else "gets ready"
                player.sendMessage("${bot.username} (level ${bot.combatLevel}) joins your group and $next. " +
                    "(${known.size}/${group.size})")
            }
            if (group.statusOf(member) == Status.WAITING && known[member] == false) {
                known[member] = true
                player.sendMessage("${bot.username} is waiting at ${group.place.name}.")
                if (near(bot, player)) {
                    BossOutingSpeechPool.say(bot, BossOutingSpeechPool.Speech.GREETING, player, group.target)
                }
            }
        }
        if (group.gathering && !group.announcedComplete && members.size == group.size && known.values.all { it }) {
            group.announcedComplete = true
            player.sendMessage("Your group is complete. Type ::group go and lead the way.")
        }
    }

    private fun near(bot: Bot, player: Player): Boolean = bot.position.isViewable(player.position)

    private fun bots(count: Int) = if (count == 1) "1 adventurer is" else "$count adventurers are"

    internal fun clear() {
        groups.keys.toList().forEach(::disband)
        nextCallAt.clear()
    }
}
