package game.bot.scripts.combat.npc

import api.bot.action.CombatLoadout
import api.bot.script.ZonedBotScript
import api.bot.script.lastEscape
import api.bot.zone.SubZone
import api.combat.death.PlayerDeathItems
import api.predef.*
import engine.coins.CoinFees
import game.bot.scripts.combat.PkBotScript
import game.content.wildernessLairs.LairFee
import game.content.wildernessLairs.WildernessLair
import game.content.wildernessLairs.WildernessLairs.lairDiedAt
import io.luna.game.model.item.Equipment
import io.luna.game.model.mob.bot.Bot
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours

/**
 * What bots mind on trips to the lairs of the Wilderness bosses, whoever lives there. They spare the fee, wear what they
 * can afford to lose, and stay away for a while after a death.
 *
 * @author cbartram
 */
internal object LairTrips {

    /** The lairs by the zones that bots know them as. */
    val ZONES: Map<SubZone, WildernessLair> = mapOf(
        SubZone.SCORPIA_LAIR to WildernessLair.SCORPIA,
        SubZone.VETION_LAIR to WildernessLair.VETION,
        SubZone.CALLISTO_LAIR to WildernessLair.CALLISTO,
        SubZone.VENENATIS_LAIR to WildernessLair.VENENATIS,
        SubZone.CALVARION_LAIR to WildernessLair.CALVARION,
        SubZone.ARTIO_LAIR to WildernessLair.ARTIO,
        SubZone.SPINDEL_LAIR to WildernessLair.SPINDEL)

    /** How long a bot stays away after it died in a lair. */
    val DEATH_BREAK = 1.hours

    /** How long a lair stays too dangerous for a bot that had enough of raids. */
    val DANGER = 3.hours

    /** How long a bot that died in a lair takes less along than it could afford. */
    val CAUTION = 24.hours

    /** The coins that a bot still has after it paid the fee, for food and gear. */
    const val RESERVE = 50_000

    /** The price from which a piece of gear is worth killing for. */
    const val VALUABLE = 30_000

    /** How many such pieces a bot wears, which is what a death leaves it, and how many after it died in a lair. */
    const val MOST_VALUABLES = 3
    private const val CAUTIOUS_VALUABLES = 1

    /**
     * How many times its usual risk a bot takes for a lair, whose loot is worth it. That is between 15 and 75 percent of its
     * wealth, as its personality has it.
     */
    private const val BOLDNESS = 3.0

    /** The part of its usual risk that a bot takes after it died in a lair. */
    private const val CAUTIOUS_RISK = 0.5

    /** How many pieces a bot leaves at home before it gives up on an outfit that it can afford to lose. */
    private const val MOST_SWAPS = 15

    /**
     * The flag of a bot that the walker may take into [lair], see [mayEnter].
     */
    fun entryFlag(lair: WildernessLair): String = "wilderness_lair_${lair.name.lowercase()}"

    /**
     * Whether [bot] has paid the fee, or can pay it and keep its [RESERVE].
     */
    fun canSpareFee(bot: Bot): Boolean {
        val due = LairFee.due(bot)
        return due == 0 || CoinFees.owned(bot) >= due.toLong() + RESERVE
    }

    private fun diedWithin(bot: Bot, time: Duration) =
        System.currentTimeMillis() - bot.lairDiedAt < time.inWholeMilliseconds

    /**
     * Whether [bot] died in a lair less than [DEATH_BREAK] ago.
     */
    fun diedRecently(bot: Bot): Boolean = diedWithin(bot, DEATH_BREAK)

    /**
     * Why [bot] stays out of the lair at [zone], or `null` if it may go.
     */
    fun entryBlocker(bot: Bot, zone: SubZone): String? = entryBlocker(bot, ZONES.getValue(zone))

    /**
     * Why [bot] stays out of [lair], or `null` if it may go.
     */
    fun entryBlocker(bot: Bot, lair: WildernessLair): String? = when {
        !lair.isOpen -> "${lair.title} is not open yet"
        diedRecently(bot) -> "the bot died in a Wilderness lair a short time ago"
        lair.charges && !canSpareFee(bot) -> "the bot can't spare the fee of the Wilderness lairs"
        else -> null
    }

    /**
     * Whether [bot] goes back to the lair at [zone] although it remembers danger there. Every visitor is raided now and
     * then, so that only what happened within [DANGER] keeps a bot away.
     */
    fun dares(bot: Bot, zone: SubZone): Boolean = zone in ZONES && !diedWithin(bot, DANGER) &&
        bot.lastEscape.let { it == null || System.currentTimeMillis() - it.time >= DANGER.inWholeMilliseconds }

    /**
     * Whether the walker may take [bot] through a door into [lair]. Only a bot that is on its way there goes in, because the
     * fee can come out of the bank.
     */
    fun mayEnter(bot: Bot, lair: WildernessLair): Boolean =
        lair.isOpen && (!lair.charges || LairFee.canPay(bot)) && headsFor(bot, lair)

    /**
     * Whether a trip or a patrol of [bot] leads into [lair].
     */
    fun headsFor(bot: Bot, lair: WildernessLair): Boolean = bot.scriptStack.scripts.any { script ->
        when (script) {
            is PkBotScript -> script.patrolDestination?.let { it in lair.area } == true
            is ZonedBotScript -> script.originalZones.any { ZONES[it] == lair }
            else -> false
        }
    }

    /**
     * Returns the best outfit of [bot] that it can afford to lose, with at most [MOST_VALUABLES] pieces that are worth
     * killing for, or `null` if it has none. Its weapon is the last piece that it leaves at home, because some bosses are
     * only fought with a few kinds.
     *
     * @param find Returns the best outfit without the items that it is given.
     */
    fun outfit(bot: Bot, find: (Set<Int>) -> CombatLoadout?): CombatLoadout? {
        val cautious = diedWithin(bot, CAUTION)
        val most = if (cautious) CAUTIOUS_VALUABLES else MOST_VALUABLES
        val atHome = HashSet<Int>()
        repeat(MOST_SWAPS) {
            val loadout = find(atHome) ?: return null
            val worn = loadout.gear.filterIndexed { slot, _ -> slot != Equipment.AMMUNITION }.filterNotNull()
                .sortedByDescending { world.economy.getPrice(it) }
            val weapon = loadout.gear[Equipment.WEAPON]
            val valuables = worn.filter { world.economy.getPrice(it) >= VALUABLE }.sortedByDescending { it == weapon }
            when {
                valuables.size > most -> atHome += valuables.drop(most)
                RevenantTrips.canRisk(bot, loadout, if (cautious) BOLDNESS * CAUTIOUS_RISK else BOLDNESS) -> return loadout
                else -> atHome += worn.drop(PlayerDeathItems.keepCount(bot)).sortedBy { it == weapon }.firstOrNull()
                    ?: return null
            }
        }
        return null
    }
}
