package api.bot.boss

import engine.bot.coordinator.EquipmentDropJobs
import api.attr.Attr
import api.bot.action.MagicOnlyCombat
import api.bot.isRealBot
import api.bot.social.BotSocialInteractions
import api.predef.rand
import engine.bot.coordinator.CombatCoordinator
import engine.bot.coordinator.PkCoverage
import engine.bot.gear.BotGearPurpose
import game.bot.scripts.NpcCombatScript
import game.bot.scripts.combat.npc.LairTrips
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.brain.BotActivity
import kotlin.time.Duration.Companion.minutes

/**
 * Carries the call of every recruiting boss party to supplied bots anywhere in the world, not only to those that
 * hear the host's advertisement at the meeting bank. When enough qualified bots are online for a boss and no party
 * for it is recruiting, the best placed one is asked to host. Idle qualified bots join an open party before their
 * ordinary activity roll, and otherwise often host one. A busy recruit or host has its current script paused, so it
 * reaches the meeting bank while the party still waits. Everything here runs on the game thread.
 *
 * @author cbartram
 */
object BossCalls {
    /**
     * How often a qualified idle bot hosts a party when none is open and enough others could join.
     */
    const val HOST_CHANCE = 0.5
    private const val HOST_COOLDOWN_MILLIS = 20 * 60_000L
    private const val HOST_SPACING_MILLIS = 10 * 60_000L
    private const val RECHECK_MILLIS = 2 * 60_000L
    private const val REJOIN_MILLIS = 15 * 60_000L
    private const val MAX_CHECKS_PER_REVIEW = 40
    private const val MAX_IDLE_CHECKS = 5
    private const val MAX_PREPARED_PER_REVIEW = 2
    private const val REPORT_INTERVAL_MILLIS = 5 * 60_000L
    private val RECRUIT_OUTING = 90.minutes

    private const val SUPPLIED_MEMORY_MILLIS = 60_000L

    private val nextCheck = Attr.map<BossTarget, Long>()
    private val suppliedUntil = Attr.map<BossTarget, Long>()
    private var Bot.bossHostAt by Attr.long()
    private val nextHostAt = HashMap<BossTarget, Long>()
    private var qualifiedAtReview: Map<BossTarget, List<Bot>> = emptyMap()
    private var joined = 0
    private var hosted = 0
    private var reportedAt = Long.MIN_VALUE

    /**
     * Calls busy supplied bots to each open party, those of players first. Friends of its members are called first and
     * then the nearest to its meeting place. The places that a player's party has left go to bots that only lack the
     * food and buy it first. After that it starts a party for each boss that has none gathering but
     * enough supplied bots online to fill it. Idle bots are left to [idleScript] for
     * joining, so the brain opens their diary session as usual. Only a supply check or a host attempt costs one of
     * the review's checks.
     * Returns a report every five minutes.
     */
    fun review(bots: Collection<Bot>, now: Long): String? {
        val free = bots.filter {
            PkCoverage.online(it) && willing(it) && BossOutings.member(it) == null && !onBossOuting(it)
        }
        val qualified = BossTarget.entries.associateWith { target ->
            free.filter { BossRecruitment.levelsQualify(it, target) }
        }
        qualifiedAtReview = qualified
        val checks = intArrayOf(MAX_CHECKS_PER_REVIEW)
        for (session in BossOutings.recruiting()) {
            val nearest = qualified.getValue(session.target).filter {
                it.scriptStack.size() != 0 && checkAt(it, session.target) <= now && interruptible(it)
            }.sortedWith(compareByDescending<Bot> { BossOutings.friendsIn(session, it) }
                .thenBy { it.position.computeLongestDistance(session.place.position) })
            for (bot in nearest) {
                if (checks[0] <= 0 || session.openSlots == 0) break
                if (!BossOutings.canJoin(bot, session)) continue
                checks[0]--
                joinScript(bot, session, now)?.let { place(bot, it) }
            }
            if (session.group == null) continue
            for (bot in nearest) {
                if (checks[0] <= 0 || session.openSlots == 0) break
                if (!BossOutings.canJoin(bot, session)) continue
                checks[0]--
                shopperScript(bot, session, now)?.let { place(bot, it) }
            }
        }
        val gathering = gathering()
        for (target in inTurn(qualified.keys, nextHostAt)) {
            val ready = qualified.getValue(target)
            if (checks[0] <= 0) break
            if (gathering.any { it.target == target } || (nextHostAt[target] ?: 0L) > now) continue
            val hosts = ready.filter {
                it.bossHostAt <= now && BossOutings.member(it) == null && !EquipmentDropJobs.huntingForOffer(it) &&
                    ready.size > target.companions && interruptible(it)
            }.sortedBy { it.position.computeLongestDistance(BossRecruitment.meetingBank(it, target).inside) }
            for (bot in hosts) {
                if (!suppliedCompanions(target, bot, ready, now, checks)) continue
                if (checks[0] <= 0) break
                checks[0]--
                val script = host(bot, target, now) ?: continue
                place(bot, script)
                break
            }
        }
        prepareForLater(qualified, now, checks)
        return report(qualified, BossOutings.recruiting(), now)
    }

    /**
     * Returns [targets] in the order in which they get a party: the one that has waited the longest first, and at random among
     * those that had none yet. Strong bots qualify for many bosses and few of them are free to host, so a fixed order would
     * leave nobody for the last ones.
     *
     * @param nextHostAt When each boss may have its next party, which is later the later its last one was.
     */
    internal fun inTurn(targets: Collection<BossTarget>, nextHostAt: Map<BossTarget, Long>): List<BossTarget> =
        targets.shuffled().sortedBy { nextHostAt[it] ?: 0L }

    /**
     * Lets a few bots get what a trip to a lair takes, such as a weapon and potions, while too few of them are online for a
     * party. Otherwise none of them would be ready once there are enough. Each bot costs one of [checks].
     *
     * @param qualified The free bots with the levels for each boss.
     */
    internal fun prepareForLater(qualified: Map<BossTarget, List<Bot>>, now: Long, checks: IntArray) {
        for ((target, bots) in qualified) {
            if (target.zone !in LairTrips.ZONES || target.groupReadiness == null || bots.size > target.companions) continue
            for (bot in bots.filter { checkAt(it, target) <= now }.take(MAX_PREPARED_PER_REVIEW)) {
                if (checks[0] <= 0) return
                checks[0]--
                BossRecruitment.recruitPurpose(bot, target)
                bot.attributes()[nextCheck.attr][target] = now + RECHECK_MILLIS
            }
        }
    }

    /**
     * Joins [bot] to [session] if it is safe to interrupt and supplied, and starts its outing at once, pausing its
     * current script if it has one.
     *
     * @return `true` if the bot joined.
     */
    fun answer(bot: Bot, session: BossOutings.Session, now: Long = System.currentTimeMillis()): Boolean {
        if (!interruptible(bot)) return false
        val script = joinScript(bot, session, now) ?: return false
        place(bot, script)
        return true
    }

    /**
     * Gives an idle qualified bot a raid before its ordinary activity roll: it joins an open party that it is supplied
     * for, one of a player first, then the one with the most of its friends and then the nearest. Or with [HOST_CHANCE] hosts one where the last review saw enough qualified bots online, at most
     * once every twenty minutes.
     */
    @JvmStatic
    fun idleScript(bot: Bot): NpcCombatScript? {
        if (!PkCoverage.online(bot) || !willing(bot) || BossOutings.member(bot) != null) return null
        val targets = BossTarget.entries.filter { BossRecruitment.levelsQualify(bot, it) }
        if (targets.isEmpty()) return null
        val now = System.currentTimeMillis()
        BossOutings.recruiting().filter { it.target in targets }
            .sortedWith(compareByDescending<BossOutings.Session> { it.group != null }
                .thenByDescending { BossOutings.friendsIn(it, bot) }
                .thenBy { bot.position.computeLongestDistance(it.place.position) })
            .firstNotNullOfOrNull { joinScript(bot, it, now) }?.let { return it }
        if (now < bot.bossHostAt || !rand(HOST_CHANCE)) return null
        val gathering = gathering()
        val checks = intArrayOf(MAX_IDLE_CHECKS)
        return targets.shuffled().firstNotNullOfOrNull { target ->
            val ready = qualifiedAtReview[target].orEmpty().filter { PkCoverage.online(it) }
            if (gathering.any { it.target == target } || (nextHostAt[target] ?: 0L) > now ||
                !suppliedCompanions(target, bot, ready, now, checks)) null
            else host(bot, target, now)
        }
    }

    /**
     * Whether this bot's personality would take part in a boss outing at all.
     */
    internal fun willing(bot: Bot): Boolean {
        val preferences = bot.preferences
        return bot.isRealBot() && !bot.isTemporary && !bot.isEventBot && !preferences.isSkiller &&
            preferences.canChooseActivity(BotActivity.PROFIT_COMBAT) &&
            !preferences.hatesActivity(BotActivity.PROFIT_COMBAT)
    }

    /**
     * Whether a bot on a boss outing script, or holding a place in a party, must not be pulled into anything else.
     */
    @JvmStatic
    fun busyWithBoss(bot: Bot): Boolean = BossOutings.member(bot) != null || onBossOuting(bot)

    /**
     * Whether a boss outing may pause this bot's current script. A paused Magic only session keeps vetoing every
     * attack that is not a spell (see `BotCombatActionHandler.permitsAttack`), so its bot could not fight.
     */
    private fun interruptible(bot: Bot): Boolean = PkCoverage.safeToRecruit(bot) &&
        bot.scriptStack.scripts.none { it is MagicOnlyCombat && it.magicOnly }

    private fun place(bot: Bot, script: NpcCombatScript) {
        if (bot.scriptStack.size() == 0) bot.scriptStack.push(script) else bot.scriptStack.pushHead(script)
    }

    /**
     * Whether enough other qualified bots own their supplies to fill this host's party, so a host is not asked to
     * wait for nobody. A supply check that is not remembered from the last minute costs one of [checks].
     */
    private fun suppliedCompanions(target: BossTarget, host: Bot, ready: List<Bot>, now: Long,
                                   checks: IntArray): Boolean {
        val needed = target.companions
        if (ready.count { it !== host } < needed) return false
        var found = 0
        for (other in ready) {
            if (other === host || checkAt(other, target) > now) continue
            val known = (other.attributes()[suppliedUntil.attr][target] ?: 0L) > now
            if (!known) {
                if (checks[0] <= 0) return false
                checks[0]--
                if (BossRecruitment.recruitPurpose(other, target) == null) {
                    other.attributes()[nextCheck.attr][target] = now + RECHECK_MILLIS
                    continue
                }
                other.attributes()[suppliedUntil.attr][target] = now + SUPPLIED_MEMORY_MILLIS
            }
            if (++found >= needed) return true
        }
        return false
    }

    private fun host(bot: Bot, target: BossTarget, now: Long): NpcCombatScript? {
        bot.bossHostAt = now + HOST_COOLDOWN_MILLIS
        val script = BossRecruitment.hostScript(bot, target, CombatCoordinator.sessionDuration(bot), forceGroup = true)
            ?: return null
        nextHostAt[target] = now + HOST_SPACING_MILLIS
        hosted++
        bot.log("Decided to host a $target party, since other bots could join.")
        return script
    }

    /** If the bot goes on with a hunt for buy offers: the party of a player calls it away, one of bots does not. */
    internal fun staysOnHunt(bot: Bot, session: BossOutings.Session): Boolean =
        session.group == null && EquipmentDropJobs.huntingForOffer(bot)

    private fun joinScript(bot: Bot, session: BossOutings.Session, now: Long): NpcCombatScript? {
        val target = session.target
        if (!willing(bot) || onBossOuting(bot) || checkAt(bot, target) > now ||
            !BossRecruitment.levelsQualify(bot, target) || !BossOutings.canJoin(bot, session) ||
            BotSocialInteractions.engaged(bot) ||
            staysOnHunt(bot, session)) return null
        val purpose = BossRecruitment.recruitPurpose(bot, target)
        if (purpose == null) {
            bot.attributes()[nextCheck.attr][target] = now + RECHECK_MILLIS
            return null
        }
        return enlist(bot, session, purpose, now)
    }

    /**
     * Joins a bot that still has to buy its food to the party of a player.
     */
    private fun shopperScript(bot: Bot, session: BossOutings.Session, now: Long): NpcCombatScript? {
        if (onBossOuting(bot) || BotSocialInteractions.engaged(bot)) return null
        val purpose = BossRecruitment.shopperPurpose(bot, session.target) ?: return null
        return enlist(bot, session, purpose, now)?.also { it.outingMembership?.shopping = true }
    }

    private fun enlist(bot: Bot, session: BossOutings.Session, purpose: BotGearPurpose, now: Long): NpcCombatScript? {
        val target = session.target
        val member = BossOutings.join(bot, session) ?: return null
        bot.attributes()[nextCheck.attr][target] = now + REJOIN_MILLIS
        joined++
        bot.log("Answered ${session.host.username}'s call for a $target party at ${session.place.name}.")
        return BossRecruitment.script(bot, target, purpose, RECRUIT_OUTING, group = true)
            .also { it.outingMembership = member }
    }

    /**
     * How many bots online have the levels and the gear to join a player at [target], and are on no other boss trip.
     */
    internal fun available(target: BossTarget): Int = qualifiedAtReview[target].orEmpty().count {
        PkCoverage.online(it) && !busyWithBoss(it) && (BossRecruitment.recruitPurpose(it, target) != null ||
            BossRecruitment.shopperPurpose(it, target) != null)
    }

    /**
     * Lets a bot whose player disbanded the group answer the next call for [target] without the usual wait.
     */
    internal fun released(bot: Bot, target: BossTarget) {
        bot.attributes()[nextCheck.attr].remove(target)
    }

    /**
     * The parties that keep bots from hosting another one for the same boss, which are only those of other bots.
     */
    private fun gathering(): List<BossOutings.Session> =
        BossOutings.recruiting(withRoom = false).filter { it.group == null }

    private fun checkAt(bot: Bot, target: BossTarget): Long = bot.attributes()[nextCheck.attr][target] ?: 0L

    private fun onBossOuting(bot: Bot): Boolean =
        bot.scriptStack.scripts.any { it is NpcCombatScript && it.bossTarget != null }

    private fun report(qualified: Map<BossTarget, List<Bot>>, open: List<BossOutings.Session>, now: Long): String? {
        if (reportedAt != Long.MIN_VALUE && now - reportedAt < REPORT_INTERVAL_MILLIS) return null
        val counts = qualified.mapValues { it.value.size }
        if (counts.values.all { it == 0 } && open.isEmpty() && joined == 0 && hosted == 0) return null
        reportedAt = now
        val parties = open.joinToString(prefix = "[", postfix = "]") {
            "${it.target}@${it.place.name} host=${it.host.username} members=${it.members.size}/${it.size} " +
                "left=${(it.deadline - now).coerceAtLeast(0) / 1000}s"
        }
        return "Boss parties: free qualified bots=$counts recruiting=$parties joined=$joined hosted=$hosted"
            .also { joined = 0; hosted = 0 }
    }
}
