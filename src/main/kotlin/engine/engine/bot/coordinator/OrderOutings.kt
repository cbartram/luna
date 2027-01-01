package engine.bot.coordinator

import api.bot.action.BotCombatActionHandler
import api.bot.action.trading.BotExchangeBasket
import api.bot.action.trading.BotExchangeKeep
import api.bot.action.trading.BotExchangeOrders
import api.bot.action.trading.BotTradeIntentions
import api.bot.action.trading.NativeOutputDemand
import api.bot.script.BotScript
import api.bot.script.ProfitGatheringGoal
import api.bot.script.findsDangerous
import api.bot.script.recentEscape
import api.bot.zone.SubZone
import api.drops.GenericDropTables
import api.predef.SKILL_THIEVING
import api.predef.ext.totalItemAmount
import api.predef.thieving
import engine.bot.coordinator.skill.SkillingCoordinator
import engine.bot.gear.BotEquipmentPreferences
import game.bot.scripts.CollectGroundItemBotScript
import game.bot.scripts.skills.PickpocketBotScript
import game.skill.thieving.pickpocketNpc.ThievingNpcType
import io.luna.game.model.mob.bot.Bot
import kotlin.math.ceil
import kotlin.time.Duration.Companion.minutes

/**
 * Outings for open buy offers that pick up what lies on the ground, or pick the pockets of Master Farmers for seeds.
 * Each is weighed by the coins that it brings for each tick that it takes, the way there and back included, and one that
 * brings too little for its time is left out. Looking at them draws no random number.
 *
 * @author cbartram
 */
internal object OrderOutings {

    /**
     * An outing and what it brings, in coins for each tick.
     */
    class Choice(val rate: Double, val start: () -> BotScript?)

    /** How long one outing takes at the most. */
    val SESSION = 15.minutes
    private val SESSION_TICKS = (SESSION.inWholeMilliseconds / 600).toInt()

    /** The least that an outing has to bring for each tick. */
    const val MIN_RATE = 0.08

    /** The most thieves that are out for the seeds of offers at once, so that bots do not all go to one place. */
    const val MOST_THIEVES = 20

    /** A seed that a session brings less often than this is not held for the bot. */
    private const val SELDOM = 0.25

    /** How much of one item a bot brings from a trip over the ground. */
    private const val MOST_CARRIED = 24

    /** The chances of the six lists of seeds in a thousand, lowest list first. */
    private val SEED_LIST_WEIGHTS = listOf(485, 243, 122, 97, 48, 5)

    /** How many seeds of each kind one successful pickpocket of a Master Farmer brings on average. */
    val SEED_CHANCES: Map<Int, Double> by lazy {
        val lists = with(GenericDropTables) {
            listOf(generalSeedDropList1, generalSeedDropList2, generalSeedDropList3, generalSeedDropList4,
                generalSeedDropList5, generalSeedDropList6)
        }
        buildMap {
            for ((list, weight) in lists.zip(SEED_LIST_WEIGHTS)) {
                val total = maxOf(1.0, list.sumOf { it.chance })
                for (item in list) {
                    val amount = (item.amount.first + item.amount.last) / 2.0
                    merge(item.id, weight / 1000.0 * item.chance / total * amount, Double::plus)
                }
            }
        }
    }

    /** How many ticks a thief of this level needs for one successful pickpocket of a Master Farmer. */
    internal fun ticksPerPocket(level: Int): Double {
        val chance = ThievingNpcType.MASTER_FARMER.chance
        val success = (chance.first + (chance.second - chance.first) * (level.coerceIn(1, 99) - 1) / 98.0 + 1) / 256.0
        val p = success.coerceIn(0.05, 1.0)
        // An attempt takes three ticks, and a failed one adds the stun.
        return (3.0 + (1.0 - p) * (ThievingNpcType.MASTER_FARMER.stunTicks + 1)) / p
    }

    /** What the offers that are left for this bot pay for up to [units] of an item: how many and for how much. */
    private fun offered(bot: Bot, id: Int, units: Double): Pair<Double, Double> {
        val levels = NativeOutputDemand.orders(bot, id)?.levels ?: return 0.0 to 0.0
        var taken = NativeOutputDemand.deskPromised(bot.world, id, System.currentTimeMillis()).toDouble()
        var left = units
        var value = 0.0
        for (level in levels) {
            val skipped = minOf(taken, level.quantity.toDouble())
            taken -= skipped
            val amount = minOf(left, level.quantity - skipped)
            left -= amount
            value += amount * level.price
        }
        return (units - left) to value
    }

    /** What a bot keeps for itself, worked out once for a look and only when it is asked for. */
    class Keeps(bot: Bot) {
        val reserve by lazy { BotExchangeKeep.reserve(bot) }
        val retained by lazy { BotTradeIntentions.retainedStock(bot) }
    }

    /**
     * If the bot may sell the item to the desks, and owns what it keeps of it for itself: otherwise what it got for
     * the offers would stay with it.
     */
    fun forSale(bot: Bot, id: Int, keeps: Keeps = Keeps(bot)): Boolean =
        BotExchangeOrders.canSell(bot, id) && kept(bot, id, keeps) <= ProfitGatheringGoal.physical(bot, id)

    /** How many of the item the bot keeps for itself: what it holds back, and one of the gear that it likes. */
    fun kept(bot: Bot, id: Int, keeps: Keeps = Keeps(bot)): Int =
        maxOf(keeps.reserve[id] ?: 0, keeps.retained[id] ?: 0, if (wears(bot, id)) 1 else 0)

    /** If the item is gear that the bot likes to have. */
    private fun wears(bot: Bot, id: Int): Boolean =
        BotEquipmentPreferences.prefers(bot, id) || bot.preferences.gear.any { id in it.equipment }

    /** How far the zone is, by its entrance on the surface when it lies below. */
    private fun distance(bot: Bot, zone: SubZone): Int =
        bot.position.computeLongestDistance(zone.entrance(bot) ?: zone.inside)

    private fun reachable(bot: Bot, zone: SubZone): Boolean = zone.entryBlocker(bot) == null &&
        !bot.findsDangerous(zone) && bot.recentEscape?.avoids(zone) != true

    /** Trips to what lies on the ground at the camps of [WorldSpawnActivities], for the items of [orders]. */
    fun pickups(bot: Bot, orders: Set<Int>, keeps: Keeps = Keeps(bot)): List<Choice> = WorldSpawnActivities.camps.mapNotNull { camp ->
        if (camp.spawns.keys.none { it in orders } || !reachable(bot, camp.zone)) return@mapNotNull null
        if (camp.zone == SubZone.LAVA_MAZE_STEEL_PLATEBODY && !WorldSpawnActivities.canCollectPlatebody(bot)) {
            return@mapNotNull null
        }
        val room = minOf(bot.inventory.computeRemainingSize() + bot.inventory.size(), MOST_CARRIED)
        val wanted = LinkedHashMap<Int, Int>()
        var value = 0.0
        var workTicks = 0.0
        var units = 0.0
        val items = camp.spawns.keys.filter {
            it in orders && NativeOutputDemand.orders(bot, it) != null && forSale(bot, it, keeps) &&
                BotExchangeBasket.workers(bot.world, setOf(it)) < camp.spawns.getValue(it)
        }
        for (id in items) {
            val spawns = camp.spawns.getValue(id)
            val most = minOf(SESSION_TICKS / camp.respawnTicks * spawns + spawns, room / items.size)
            val (amount, coins) = offered(bot, id, most.toDouble())
            // An item whose offers are not worth the work alone is not taken on.
            if (amount < 1.0 || coins < minimumValue()) continue
            wanted[id] = amount.toInt()
            value += coins
            units += amount
            workTicks = maxOf(workTicks, (amount - spawns).coerceAtLeast(0.0) * camp.respawnTicks / spawns)
        }
        val rate = value / (2 * distance(bot, camp.zone) + workTicks + 2 * units).coerceAtLeast(1.0)
        if (wanted.isEmpty() || value < minimumValue() || rate < MIN_RATE) return@mapNotNull null
        Choice(rate) {
            BotExchangeBasket.take(bot, wanted, SESSION)?.let { basket ->
                val targets = basket.parts.associate { it.itemId to bot.totalItemAmount(it.itemId) + it.quantity }
                CollectGroundItemBotScript(bot, targets, SESSION, mutableListOf(camp.zone), persistentOnly = true)
                    .also { it.basket = basket }
            }
        }
    }

    /** A session at the Master Farmers of Draynor Village for the seeds of [orders], or `null`. */
    fun pickpocket(bot: Bot, orders: Set<Int>, keeps: Keeps = Keeps(bot)): Choice? {
        val level = minOf(bot.thieving.level, bot.thieving.staticLevel)
        if (level < ThievingNpcType.MASTER_FARMER.level || orders.none { it in SEED_CHANCES } ||
            !BotCombatActionHandler.mayGainExperience(bot, SKILL_THIEVING) ||
            !SkillingCoordinator.hasThievingFood(bot) || !reachable(bot, SubZone.DRAYNOR_MAIN) ||
            BotExchangeBasket.workers(bot.world, SEED_CHANCES.keys) >= MOST_THIEVES) return null
        val pockets = SESSION_TICKS / ticksPerPocket(level)
        val found = orders.filter {
            it in SEED_CHANCES && NativeOutputDemand.orders(bot, it) != null && forSale(bot, it, keeps)
        }.mapNotNull { id ->
            val expected = pockets * SEED_CHANCES.getValue(id)
            val (amount, coins) = offered(bot, id, expected)
            // What a session brings on average, so that many thieves do not hold more than they find.
            val most = ceil(expected).toInt()
            if (expected < SELDOM || amount <= 0.0 || offered(bot, id, most.toDouble()).second < minimumValue()) null
            else Triple(id, most, coins)
        }.sortedByDescending { it.third }
        val value = found.sumOf { it.third }
        val rate = value / (2 * distance(bot, SubZone.DRAYNOR_MAIN) + SESSION_TICKS)
        if (value < minimumValue() || rate < MIN_RATE) return null
        return Choice(rate) {
            BotExchangeBasket.take(bot, found.associate { it.first to it.second }, SESSION)?.let { basket ->
                PickpocketBotScript(bot, setOf(ThievingNpcType.MASTER_FARMER), SESSION,
                    mutableListOf(SubZone.DRAYNOR_MAIN), sellOnCompletion = false).also { it.basket = basket }
            }
        }
    }

    private fun minimumValue(): Int = io.luna.Luna.settings().exchange().botMinOffer()
}
