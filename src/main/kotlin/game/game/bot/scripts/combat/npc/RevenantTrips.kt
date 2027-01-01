package game.bot.scripts.combat.npc

import api.bot.action.CombatLoadout
import api.bot.action.PkRiskBudget
import api.bot.action.food.BotFood
import api.bot.script.findsDangerous
import api.bot.script.recentEscape
import api.bot.zone.SubZone
import api.combat.death.PlayerDeathItems
import api.predef.*
import com.google.common.collect.ImmutableSetMultimap
import com.google.common.collect.SetMultimap
import engine.bot.coordinator.CombatCoordinator
import engine.bot.gear.BotGearPurpose
import game.bot.scripts.combat.RevenantBotScript
import game.combat.npcHooks.revenants.EthereumBracelet
import game.content.revenantCaves.RevenantCaves
import game.content.revenantCaves.RevenantCaves.revenantFeeLostAt
import game.content.revenantCaves.RevenantCaves.revenantFeePaid
import io.luna.Luna
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Item
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.brain.BotActivity
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/**
 * Trips of bots to the Revenant Caves, for the loot or for a Slayer task. The caves cost a fee that a death inside
 * forfeits, revenants pick the attack that their target withstands worst, and players may attack there. So only bots go
 * that are strong enough, can spare the fee and can afford to lose what they wear.
 *
 * @author cbartram
 */
internal object RevenantTrips {

    /**
     * The combat readiness of a camp where bots never go.
     */
    private const val NEVER = Int.MAX_VALUE

    /**
     * A part of the caves with the revenants that bots hunt there.
     *
     * @property minimum The combat readiness from which bots go.
     * @property guarded The combat readiness from which bots go with a bracelet of ethereum.
     * @property names The names of its revenants.
     */
    class Camp(val zone: SubZone, val minimum: Int, val guarded: Int, vararg names: String) {
        val names: Set<String> = names.toSet()
    }

    /**
     * The camps, the one that pays best for the time and food first. Below half its health a revenant heals about as
     * fast as most bots hurt it, and hardly a hit of it misses. So the small ones die fast and pay well, while the
     * hobgoblins and all above them cost about as much food as they drop, or more. A bracelet of ethereum saves most of
     * the food, but does not make a kill any faster, so it only opens the camps up to the hobgoblins. Bots do not hunt the
     * pyrefiends in the east, because the way there leads past the dark beasts.
     */
    val CAMPS = listOf(
        Camp(SubZone.REVENANT_GOBLINS, 75, 75, "Revenant goblin", "Revenant imp"),
        Camp(SubZone.REVENANT_PYREFIENDS, 95, 85, "Revenant pyrefiend"),
        Camp(SubZone.REVENANT_HOBGOBLINS, NEVER, 95, "Revenant hobgoblin")
    )

    val ZONES: Set<SubZone> = CAMPS.map { it.zone }.toSet()

    /**
     * The combat readiness of the weakest bots that go.
     */
    val READINESS = CAMPS.minOf { it.minimum }

    /**
     * The ether that a bracelet needs for a whole trip to a camp which is too strong without it.
     */
    private const val GUARD_ETHER = 200

    /**
     * Whether [bot] may be at [zone] in the style of [purpose] only as long as its bracelet protects it.
     */
    fun needsBracelet(bot: Bot, zone: SubZone?, purpose: BotGearPurpose): Boolean =
        CAMPS.any { it.zone == zone && it.minimum > CombatCoordinator.combatReadiness(bot, purpose) }

    /**
     * The coins that a bot still has after it paid the fee, for food and gear.
     */
    const val RESERVE = 50_000

    private val PURPOSES = listOf(BotGearPurpose.MELEE, BotGearPurpose.RANGED)

    /**
     * How long a bot stays away after it died inside, so that it doesn't pay the fee time after time.
     */
    val DEATH_BREAK = 2.hours

    /**
     * Whether [bot] has paid the fee or has the coins to.
     */
    fun canSpareFee(bot: Bot): Boolean =
        bot.revenantFeePaid || RevenantCaves.ownedCoins(bot) >= RevenantCaves.FEE + RESERVE

    /**
     * Whether [bot] died in the caves less than [DEATH_BREAK] ago.
     */
    fun diedRecently(bot: Bot): Boolean = !bot.revenantFeePaid &&
        System.currentTimeMillis() - bot.revenantFeeLostAt < DEATH_BREAK.inWholeMilliseconds

    /**
     * Why [bot] stays out of the caves, or `null` if it may go.
     */
    fun entryBlocker(bot: Bot): String? = when {
        !canSpareFee(bot) -> "the bot can't spare the fee of the Revenant Caves"
        diedRecently(bot) -> "the bot died in the Revenant Caves a short time ago"
        else -> null
    }

    /**
     * Whether [bot] fights well enough in melee or Ranged for the weakest camp.
     */
    fun strongEnough(bot: Bot): Boolean = PURPOSES.any { CombatCoordinator.combatReadiness(bot, it) >= READINESS }

    /**
     * Whether the walker may take [bot] through an entrance. The fee can come out of the bank, so a bot that has not
     * paid goes in only on its way to the revenants, and never because the caves are the shortest way to somewhere else.
     */
    fun mayEnter(bot: Bot): Boolean = bot.revenantFeePaid ||
        (bot.scriptStack.current() as? RevenantBotScript)?.paysFee() == true

    /**
     * Whether [bot] can hunt with [outfit] in the style of [purpose]. Magic robes leave a bot open to the melee and
     * Ranged attacks of revenants, so bots hunt in melee or with Ranged.
     */
    fun suits(bot: Bot, purpose: BotGearPurpose, outfit: CombatLoadout): Boolean =
        purpose in PURPOSES && canRisk(bot, outfit)

    /**
     * Whether [bot] can afford to lose [outfit], with the share of its wealth that its personality risks.
     *
     * @param part The part of that share that the bot risks this time.
     */
    fun canRisk(bot: Bot, outfit: CombatLoadout, part: Double = 1.0): Boolean {
        val share = PkRiskBudget.basisPoints(bot.personality.confidence, bot.personality.intelligence,
            bot.preferences.activities[BotActivity.PKING] ?: 0.0)
        val losesItems = PlayerDeathItems.losesItems(bot, Luna.settings().game().betaMode())
        return PkRiskBudget.assessor(bot, losesItems, (share * part).toInt())(
            emptyList(), outfit.gear.filterNotNull().map { Item(it) }, false).withinBudget
    }

    /**
     * Returns a trip for the loot, or `null` if [bot] is too weak, has too little food, can't spare the fee or its
     * outfit, or keeps away.
     */
    fun candidate(bot: Bot, duration: Duration): RevenantBotScript? {
        if (entryBlocker(bot) != null || BotFood.count(bot) < BotFood.MONSTER_TRIP) return null
        val purposes = PURPOSES
            .map { it to CombatCoordinator.combatReadiness(bot, it) }
            .filter { (_, readiness) -> readiness >= READINESS }
            .sortedByDescending { (_, readiness) -> readiness }
        for ((purpose, readiness) in purposes) {
            val outfit = CombatLoadout.find(bot, purpose) ?: continue
            if (outfit.gear[Equipment.WEAPON] == null || !suits(bot, purpose, outfit)) continue
            val camp = choose(bot, purpose) ?: continue
            return RevenantBotScript(bot, minOf(duration, 90.minutes), mutableListOf(camp.zone), targets(listOf(camp)), purpose)
        }
        return null
    }

    /**
     * The camp for a trip of [bot] in the style of [purpose], or `null` if it can fight at none. Of the camps with the
     * fewest hunters it is the one that pays best, which is the strongest one for a bot with a bracelet of ethereum.
     */
    fun choose(bot: Bot, purpose: BotGearPurpose): Camp? {
        val readiness = CombatCoordinator.combatReadiness(bot, purpose)
        val guarded = EthereumBracelet.etherOf(bot) >= GUARD_ETHER
        return (if (guarded) CAMPS.reversed() else CAMPS).filter {
            (if (guarded) it.guarded else it.minimum) <= readiness && bot.recentEscape?.avoids(it.zone) != true && !bot.findsDangerous(it.zone) &&
                CampRules.suppliesOwned(bot, it.zone)
        }.minByOrNull { hunters(bot, it.zone) }
    }

    /**
     * How many others are in [zone] or on a trip to it.
     */
    private fun hunters(bot: Bot, zone: SubZone): Int = world.players.count { other ->
        other !== bot && (other.position in zone.area || other is Bot && other.scriptStack.scripts.any {
            it is RevenantBotScript && zone in it.originalZones && !it.isTerminated() && !it.isFinished()
        })
    }

    /**
     * The revenants to hunt in each zone of [camps].
     */
    fun targets(camps: Collection<Camp>): SetMultimap<SubZone, String> {
        val targets = ImmutableSetMultimap.builder<SubZone, String>()
        camps.forEach { targets.putAll(it.zone, it.names) }
        return targets.build()
    }
}
