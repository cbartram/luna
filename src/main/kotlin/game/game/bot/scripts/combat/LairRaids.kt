package game.bot.scripts.combat

import api.bot.action.PkClanPolicy
import api.bot.script.recentEscape
import api.killcount.CountedBoss
import api.predef.*
import engine.bot.coordinator.PkCoverage
import game.bot.scripts.combat.LairRaid.Phase
import game.bot.scripts.combat.npc.LairTrips
import game.content.wildernessLairs.WildernessLair
import io.luna.Luna
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.LairRaidSettings
import java.util.EnumMap
import java.util.IdentityHashMap
import kotlin.math.exp
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

/**
 * Sends player killers to the lairs of the Wilderness bosses. The hotter a lair is, the sooner a raid comes, and never
 * more than one at a time. A lair is left alone for a while after each, and until its boss has died again.
 *
 * Strong clan members are few, so the clan that has the most of them free leads a raid, and others join it as allies for
 * as long as it takes.
 *
 * @param settings How often raids come.
 * @param roll Returns a random number from 0 to 1.
 * @param onTrip Whether a bot still hunts, which a raider has to. The second value is whether the raid has begun.
 * @param available Whether a bot can go on a raid now, alone or with a clan.
 * @param send Sends a bot that is not hunting yet, and returns whether it goes.
 * @param clanOf Returns the clan of a bot, by the number of its cape.
 * @author cbartram
 */
internal class LairRaids(
    private val settings: () -> LairRaidSettings = { Luna.settings().bots().lairRaids() },
    private val roll: () -> Double = { rand().nextDouble() },
    private val onTrip: (Bot, Boolean) -> Boolean = { bot, begun -> PkCoverage.staysOnRaid(bot, begun) },
    private val available: (Bot, Boolean, Long) -> Boolean = { bot, clan, now -> PkCoverage.live.canRaid(bot, clan, now) },
    private val send: (Bot, Boolean, Long) -> Boolean = { bot, clan, now -> PkCoverage.live.sendToRaid(bot, clan, now) },
    private val clanOf: (Bot) -> Int? = { PkClanPolicy(it).cape }) {

    /**
     * A raid that is due, until somebody is free to make it.
     *
     * @author cbartram
     */
    private class Call(val clan: Boolean, val ambush: Boolean, val madeAt: Long)

    companion object {

        /** The combat level of the weakest PKers that come alone, and with others. */
        const val SINGLE_LEVEL = 80
        const val GROUP_LEVEL = 70

        /** How many make up a clan raid. */
        val PARTY = 3..6

        /** The part of all hunting PKers that raids may take, so that the other places keep theirs. */
        const val MOST_PKERS = 1.0 / 3.0

        /** How many raids a minute come to a lair with the most heat, at the normal rate. */
        private const val RAIDS_PER_MINUTE = 1.0 / 25.0

        /** How long a raid that is due waits for PKers, and how long it waits for a clan before a single one will do. */
        private val CALL = 10.minutes
        private val CLAN_CALL = 4.minutes

        /** How long raiders wait for each other, and how long they have to get in. */
        private val GATHER = 8.minutes
        private val ENTER = 3.minutes

        /** How long they stay, and when they leave at the latest if they are still in a fight. */
        private val SINGLE_STAY = 90_000L
        private val CLAN_STAY = 240_000L
        private val LONGEST = 10.minutes

        /** How long a lair is left alone after raiders did not get together. */
        private val FAILED_PAUSE = 5.minutes

        val live = LairRaids()
    }

    val heat = LairHeat()
    private val counts = LairTripCounts()
    private val raids = EnumMap<WildernessLair, LairRaid>(WildernessLair::class.java)
    private val calls = EnumMap<WildernessLair, Call>(WildernessLair::class.java)
    private val byRaider = IdentityHashMap<Bot, LairRaid>()
    private var reviewedAt = 0L

    /**
     * The raid that [player] takes part in, or `null`.
     */
    fun raidOf(player: Player): LairRaid? = if (byRaider.isEmpty()) null else byRaider[player]

    /**
     * The raid on [lair] that is going on, or `null`.
     */
    fun raidOn(lair: WildernessLair): LairRaid? = raids[lair]

    /**
     * Whether [first] and [second] are on the same raid, which makes them allies.
     */
    fun together(first: Player, second: Player): Boolean =
        first !== second && raidOf(first).let { it != null && it === raidOf(second) }

    /**
     * Notes that [boss] died.
     */
    fun killed(boss: CountedBoss, now: Long = System.currentTimeMillis()) {
        val lair = WildernessLair.BOSS_LAIRS.firstOrNull { it.boss == boss } ?: return
        heat.killed(lair, now)
        counts.bossKills++
    }

    /**
     * Notes that [item] dropped at [position].
     */
    fun dropped(position: Position, item: Item, now: Long = System.currentTimeMillis()) {
        val lair = WildernessLair.at(position) ?: return
        heat.dropped(lair, world.economy.getPrice(item.id).toLong() * item.amount, now)
    }

    /**
     * Notes that [source] killed [victim].
     */
    fun died(victim: Player, source: Mob?) {
        counts.died(victim, source)
        (source as? Player)?.let(::raidOf)?.let { if (victim !in it.members) it.kills++ }
        raidOf(victim)?.let {
            it.losses++
            leave(it, victim as Bot)
        }
    }

    private fun leave(raid: LairRaid, raider: Bot) {
        raid.members -= raider
        byRaider -= raider
    }

    /**
     * Brings heat, raids and counts up to date with [players], who are all that are online.
     *
     * @return What to log about the trips to the lairs, or `null` if it is not time for that.
     */
    fun review(players: Collection<Player>, now: Long = System.currentTimeMillis()): String? {
        val time = if (reviewedAt == 0L) Duration.ZERO else (now - reviewedAt).coerceIn(0, 60_000).milliseconds
        reviewedAt = now
        for ((lair, visitors) in players.filter { raidOf(it) == null }.groupBy { WildernessLair.at(it.position) }) {
            if (lair != null && lair != WildernessLair.ESCAPE_CAVES) heat.visited(lair, visitors.size, time, now)
        }
        raids.values.toList().forEach { advance(it, now) }
        for (lair in WildernessLair.BOSS_LAIRS.shuffled()) {
            if (lair in raids || !lair.isOpen || !heat.allowsRaid(lair, now)) continue
            call(lair, time, now)?.let { answer(lair, it, players, now) }
        }
        return counts.review(players, raids.values, now)
    }

    /**
     * The raid that is due at [lair], or `null` if none is.
     */
    private fun call(lair: WildernessLair, time: Duration, now: Long): Call? {
        calls[lair]?.let { if (now - it.madeAt < CALL.inWholeMilliseconds) return it else calls -= lair }
        if (roll() >= chance(lair, time, now)) return null
        val clan = lair.multi && roll() < settings().clanShare()
        return Call(clan, roll() < settings().ambushShare(), now).also { calls[lair] = it }
    }

    /**
     * How likely it is that a raid on [lair] became due within [time].
     */
    fun chance(lair: WildernessLair, time: Duration, now: Long): Double = 1.0 - exp(
        -settings().frequency() * RAIDS_PER_MINUTE * heat.of(lair, now) / LairHeat.MOST * (time / 1.minutes))

    private fun answer(lair: WildernessLair, call: Call, players: Collection<Player>, now: Long) {
        val bots = players.filterIsInstance<Bot>()
        val hunting = bots.count { onTrip(it, false) }
        val room = maxOf(PARTY.last, (hunting * MOST_PKERS).toInt()) - byRaider.size
        if (room < 1) return
        val waitsForClan = now - call.madeAt < CLAN_CALL.inWholeMilliseconds
        val raid = (if (call.clan) start(lair, call, true, bots, room, now) else null)
            ?: (if (call.clan && waitsForClan) null else start(lair, call, false, bots, room, now)) ?: return
        calls -= lair
        counts.raided(raid)
        logger.info("Lair raid sets out: {}.", raid)
    }

    private fun start(lair: WildernessLair, call: Call, clan: Boolean, bots: List<Bot>, room: Int, now: Long): LairRaid? {
        val ambush = if (call.ambush) LairRaid.ambushes(lair, clan).randomOrNull() else null
        val least = if (clan) PARTY.first else 1
        val free = bots.filter {
            suits(it, lair, ambush, if (clan) GROUP_LEVEL else SINGLE_LEVEL) && available(it, clan, now)
        }
        val party = if (clan) clanParty(free, room) else listOfNotNull(free.randomOrNull())
        if (party.size < least) return null
        val members = party.filter { send(it, clan, now) }
        if (members.size < least) return null
        val raid = LairRaid(lair, members, clan, ambush, now)
        raids[lair] = raid
        members.forEach { byRaider[it] = raid }
        return raid
    }

    /**
     * The strongest members of the clan that has the most of them in [free], and allies of other clans up to a full party.
     */
    private fun clanParty(free: List<Bot>, room: Int): List<Bot> {
        val clans = free.groupBy(clanOf).filterKeys { it != null }.values.shuffled().sortedByDescending { it.size }
        return clans.flatMap { clan -> clan.sortedByDescending { it.combatLevel } }.take(minOf(PARTY.last, room))
    }

    private fun suits(bot: Bot, lair: WildernessLair, ambush: Position?, level: Int): Boolean =
        bot.combatLevel >= level && raidOf(bot) == null && LairTrips.entryBlocker(bot, lair) == null &&
            bot.recentEscape?.let {
                it.avoids(LairRaid.meeting(lair, ambush)) || ambush != null && it.avoids(ambush) ||
                    it.zone?.let(LairTrips.ZONES::get) == lair
            } != true

    /**
     * Takes [raid] a step further: in, once everybody is there or the wait is over, and home after a while.
     */
    private fun advance(raid: LairRaid, now: Long) {
        val begun = raid.phase == Phase.RAIDING
        raid.members.filter { !it.isAlive || it.state != EntityState.ACTIVE || !onTrip(it, begun) }
            .forEach { leave(raid, it) }
        val least = if (raid.isClan) PARTY.first else 1
        if (!begun) {
            val here = raid.members.filter(raid::isAtMeeting)
            val late = now - raid.startedAt >= GATHER.inWholeMilliseconds
            when {
                raid.members.size < least || late && here.size < least -> end(raid, "did not get together", FAILED_PAUSE, now)
                late || here.size == raid.members.size -> enter(raid, here, least, now)
            }
            return
        }
        if (raid.arrivedAt == null && raid.members.any(raid::isThere)) raid.arrivedAt = now
        val arrivedAt = raid.arrivedAt
        val done = if (arrivedAt == null) now - raid.enteredAt >= ENTER.inWholeMilliseconds
            else now - arrivedAt >= if (raid.isClan) CLAN_STAY else SINGLE_STAY
        when {
            raid.members.size < if (raid.isClan) 2 else 1 -> over(raid, "is beaten", now)
            now - raid.enteredAt >= LONGEST.inWholeMilliseconds || done && raid.members.none(::fights) ->
                over(raid, "goes home", now)
        }
    }

    private fun fights(raider: Bot) = raider.combat.inCombat() && raider.combat.lastCombatWith is Player

    private fun enter(raid: LairRaid, here: List<Bot>, least: Int, now: Long) {
        val ready = here.filter { bot -> raid.entrance?.let { LairTrips.entryBlocker(bot, it) } == null }
        raid.members.filter { it !in ready }.forEach { leave(raid, it) }
        if (ready.size < least) return end(raid, "can't spare the fee", FAILED_PAUSE, now)
        raid.phase = Phase.RAIDING
        raid.enteredAt = now
        logger.info("Lair raid begins: {}.", raid)
    }

    private fun over(raid: LairRaid, outcome: String, now: Long) {
        heat.raided(raid.lair, settings().pauseMinutes().minutes, now)
        end(raid, outcome, null, now)
    }

    private fun end(raid: LairRaid, outcome: String, pause: Duration?, now: Long) {
        pause?.let { heat.rest(raid.lair, it, now) }
        raids -= raid.lair
        raid.members.forEach { byRaider -= it }
        logger.info("Lair raid {} after {} seconds, with {} kills and {} losses: {}.", outcome,
                    (now - raid.startedAt) / 1000, raid.kills, raid.losses, raid)
    }
}
