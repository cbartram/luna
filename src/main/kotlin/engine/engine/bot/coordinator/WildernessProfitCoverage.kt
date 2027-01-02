package engine.bot.coordinator

import api.bot.action.PkRiskBudget
import api.bot.script.BotScript
import api.bot.script.ZonedBotScript
import api.bot.script.recentEscape
import api.bot.zone.SubZone
import api.predef.mining
import api.predef.magic
import api.predef.thieving
import api.predef.rand
import engine.bot.coordinator.skill.MiningScriptFactory
import engine.bot.coordinator.skill.SkillingCoordinator
import engine.bot.gear.BotGearPurpose
import engine.controllers.Controllers.inWilderness
import game.bot.scripts.NpcDropGatheringScript
import game.bot.scripts.combat.PkBotScript
import game.bot.scripts.combat.RevenantBotScript
import game.bot.scripts.combat.npc.RevenantTrips
import game.bot.scripts.combat.npc.ZombiePirateTrips
import game.bot.scripts.skills.HerbGatheringScript
import game.bot.scripts.skills.MineBotScript
import game.bot.scripts.skills.PickpocketBotScript
import game.bot.scripts.skills.TelegrabBotScript
import game.content.revenantCaves.AncientArtefacts
import game.skill.magic.telekineticGrab.TelekineticGrabAction
import game.skill.thieving.pickpocketNpc.ThievingNpcType.ROGUE
import game.skill.mining.Ore
import io.luna.game.model.Position
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.brain.BotActivity
import java.util.IdentityHashMap
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/**
 * Sends non-PKers on ordinary, supply-gated profit trips to Wilderness camps.
 * Each destination has its own population-scaled capacity so one camp cannot absorb the entire rollout.
 *
 * @author lare96
 */
internal object WildernessProfitCoverage {
    /**
     * An existing profit activity and its trip budget at the reference population.
     *
     * @property zones Where its trips go, [zone] unless it has several camps.
     * @property pause The least time between the starts of two trips.
     *
     * @author lare96
     */
    private enum class Route(val zone: SubZone, val fullTarget: Int, val level: Int, val zones: Set<SubZone> = setOf(zone),
                             val pause: Duration = Duration.ZERO) {
        EDGEVILLE_HERBS(SubZone.EDGEVILLE_DUNGEON_CHAOS_DRUIDS, 10, 25),
        ZOMBIE_PIRATES(SubZone.LVL_12_WILDERNESS_CHAOS_TEMPLE, 12, ZombiePirateTrips.READINESS),
        DEEP_TEMPLE(SubZone.LVL_40_WILDERNESS_CHAOS_TEMPLE, 4, 55),
        WINE(SubZone.LVL_12_WILDERNESS_CHAOS_TEMPLE, 6, TelekineticGrabAction.LEVEL),
        ROGUE_CAMP(SubZone.WILDERNESS_ROGUE_CAMP, 4, ROGUE.level),
        GREEN_DRAGONS(SubZone.GREEN_DRAGONS, 12, 75),
        RUNITE(SubZone.DEEP_WILDERNESS_RUNITE_ROCKS, 2, Ore.RUNE.level),
        // One hunter brings in some 70,000 coins an hour, so the pause decides how many new coins the caves give a day.
        REVENANTS(SubZone.REVENANT_GOBLINS, 4, RevenantTrips.READINESS, RevenantTrips.ZONES, pause = 3.hours);

        operator fun contains(position: Position): Boolean = zones.any { position in it.area }

        fun avoidedBy(bot: Bot): Boolean = bot.recentEscape.let { escape -> escape != null && zones.all(escape::avoids) }

        fun accepts(script: ZonedBotScript): Boolean = when (this) {
            GREEN_DRAGONS -> script is NpcDropGatheringScript && script.sellOnCompletion
            WINE -> script is TelegrabBotScript && script.profit && script.itemId == TelegrabBotScript.WINE
            ROGUE_CAMP -> script is PickpocketBotScript && script.sellOnCompletion && ROGUE in script.npcs
            RUNITE -> script is MineBotScript && script.profitMining && Ore.RUNE in script.ores
            ZOMBIE_PIRATES -> ZombiePirateTrips.isTrip(script)
            REVENANTS -> script is RevenantBotScript
            else -> script is HerbGatheringScript
        }

        fun eligible(bot: Bot): Boolean {
            val skilling = this == RUNITE || this == WINE || this == ROGUE_CAMP
            val activity = if (skilling) BotActivity.PROFIT_SKILLS else BotActivity.PROFIT_COMBAT
            if (!bot.preferences.canChooseActivity(activity)) return false
            return when (this) {
                RUNITE -> bot.mining.level >= level
                WINE -> bot.magic.staticLevel >= level
                ROGUE_CAMP -> bot.thieving.level >= level && bot.personality.confidence >= 0.5 &&
                    PkRiskBudget.hasBudget(bot)
                REVENANTS -> RevenantTrips.strongEnough(bot) && RevenantTrips.entryBlocker(bot) == null
                else -> CombatCoordinator.combatReadiness(bot, BotGearPurpose.MELEE) >= level
            }
        }

        fun create(bot: Bot, duration: Duration): ZonedBotScript? = when (this) {
            GREEN_DRAGONS -> CombatCoordinator.profitDropGatheringScript(bot, duration, zone)
            WINE -> if (zone in TelegrabBotScript.wineZones(bot, profit = true)) {
                TelegrabBotScript(bot, TelegrabBotScript.WINE, true, duration, mutableListOf(zone), ownedRunesOnly = true)
                    .takeIf { it.isEligible() }
            } else null
            ROGUE_CAMP -> if (SkillingCoordinator.hasThievingFood(bot) && zone.entryBlocker(bot) == null) {
                PickpocketBotScript(bot, setOf(ROGUE), duration, mutableListOf(zone), sellOnCompletion = true)
            } else null
            RUNITE -> MiningScriptFactory.profitCandidate(bot, bot.mining.level, mine = zone)
                ?.start(mutableListOf(), duration) as? MineBotScript
            ZOMBIE_PIRATES -> ZombiePirateTrips.candidate(bot, duration)
            REVENANTS -> RevenantTrips.candidate(bot, duration)
            else -> HerbGatheringScript.profitCandidate(bot, duration, zone)
        }
    }

    private val arriving = IdentityHashMap<ZonedBotScript, Long>()
    private val retryAt = IdentityHashMap<Bot, Long>()
    private val nextStart = LongArray(Route.entries.size)
    private var reportedAt = Long.MIN_VALUE

    /**
     * Queued and paused trips also reserve the bot, including trips restored before the first review.
     */
    internal fun pendingGreenDragons(stack: List<BotScript>): NpcDropGatheringScript? =
        stack.firstOrNull { it is NpcDropGatheringScript && it.isGreenDragonProfitTrip &&
            !it.isTerminated() && !it.isFinished() } as? NpcDropGatheringScript

    fun review(bots: Collection<Bot>, now: Long): String? {
        val loggedIn = bots.filter(PkCoverage::online)
        val population = loggedIn.filter { it.isAlive && !it.preferences.isPker }
        retryAt.keys.retainAll(population.toSet())
        val active = IntArray(Route.entries.size)
        val committed = IntArray(Route.entries.size)
        val observed = HashSet<ZonedBotScript>()
        val eligible = ArrayList<Bot>()
        for (bot in population) {
            val stack = bot.scriptStack.scripts
            // The arrival deadline frees a camp slot for a replacement. The original bot still owns its trip.
            val dragonTrip = pendingGreenDragons(stack)
            if (dragonTrip != null) {
                dragonTrip.greenDragonLog?.observe(now)
            } else if ((retryAt[bot] ?: 0L) <= now && PkCoverage.safeToRecruit(bot)) {
                eligible += bot
            }
            if (stack.any { it is PkBotScript && !it.isTerminated() && !it.isFinished() }) continue
            val script = stack.firstOrNull { it is ZonedBotScript && !it.isTerminated() && !it.isFinished() }
                as? ZonedBotScript ?: continue
            val present = bot.inWilderness()
            val route = Route.entries.firstOrNull { it.accepts(script) &&
                (script.zones.isNotEmpty() && it.zones.containsAll(script.zones) ||
                    present && script.zones.any { zone -> zone in it.zones && bot.position in zone.area }) }
                ?: continue
            observed += script
            if (present && bot.position in route) {
                active[route.ordinal]++
                committed[route.ordinal]++
                arriving.remove(script)
            } else if (now < arriving.getOrPut(script) { now + 240_000L }) {
                committed[route.ordinal]++
            }
        }
        arriving.keys.retainAll(observed)

        // A route with a pause is thin enough already, so it has room for one trip however few bots are online.
        val targets = Route.entries.map {
            maxOf(PkCoverage.scaled(loggedIn.size, it.fullTarget), if (it.pause > Duration.ZERO) 1 else 0)
        }
        for (route in Route.entries.shuffled()) {
            val id = route.ordinal
            var starts = minOf(if (route.pause > Duration.ZERO) 1 else 2, targets[id] - committed[id])
            if (starts <= 0 || now < nextStart[id]) continue
            val candidates = eligible.asSequence().filter { route.eligible(it) }
                // Only hunters get to the Emblem Trader, so bots with something for him go first.
                .sortedWith(compareByDescending<Bot> { route == Route.REVENANTS && AncientArtefacts.ownsSellable(it) }
                                .thenBy { it.position.computeLongestDistance(route.zone.inside) })
            var attempts = 8
            for (bot in candidates) {
                if (starts <= 0 || attempts <= 0) break
                if ((retryAt[bot] ?: 0L) > now || !PkCoverage.safeToRecruit(bot) ||
                    route.avoidedBy(bot)) continue
                attempts--
                retryAt[bot] = now + 120_000L
                val trip = route.create(bot, rand(28, 45).minutes) ?: continue
                bot.scriptStack.pushHead(trip)
                if (trip is NpcDropGatheringScript) trip.greenDragonLog?.stage("assigned")
                arriving[trip] = now + 240_000L
                nextStart[id] = now + route.pause.inWholeMilliseconds
                committed[id]++
                starts--
            }
        }

        if (reportedAt == Long.MIN_VALUE) reportedAt = now
        if (now - reportedAt < 60_000L) return null
        reportedAt = now
        val routes = Route.entries.associateWith {
            val id = it.ordinal
            "active=${active[id]} incoming=${committed[id] - active[id]} target=${targets[id]}"
        }
        return "Wilderness profit coverage online=${loggedIn.size} active=${active.sum()} routes=$routes"
    }
}
