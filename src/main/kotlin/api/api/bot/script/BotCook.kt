package api.bot.script

import api.bot.action.tools.BotTools
import api.bot.action.trading.BotSupplyLots
import api.bot.isRealBot
import api.predef.ext.canUseWantedItem
import api.predef.ext.totalItemAmount
import engine.bot.coordinator.skill.BotAimJobs
import engine.bot.coordinator.skill.BotProductionPlanner
import engine.bot.coordinator.skill.BotProductionPlanner.AimStock
import game.bot.scripts.trading.TradeBotScript
import game.skill.cooking.cookFood.CookingSuccess
import game.skill.cooking.cookFood.Food
import io.luna.game.model.World
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.memory.BotSupplyMemory.Stock
import java.util.WeakHashMap
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/**
 * Lets a stable share of the accounts that like Cooking buy raw fish in lots, cook it and sell the meals. That way fish
 * that its owner cannot cook reaches those who eat it.
 *
 * @author cbartram
 */
object BotCook {

    /**
     * How many of a hundred accounts that like Cooking are cooks.
     */
    private const val SHARE = 25

    /**
     * How many raw fish of one kind a cook stocks at once.
     */
    private const val LOT = 100

    /**
     * What a cook gives for one experience point of a recipe, in coins. That makes raw fish worth more to it than the
     * meals alone bring.
     */
    private const val COINS_PER_EXPERIENCE = 0.5

    /**
     * The most of its coins that a cook gives for the experience of one lot.
     */
    private const val MOST_LOSS = 0.1

    /**
     * How many bots online have to be able to cook a fish before others catch it to sell.
     */
    private const val ENOUGH_COOKS = 3

    /**
     * How long the count of cooks online stands: ten minutes.
     */
    private const val COUNT_TICKS = 1_000L

    /**
     * How long a cook keeps raw fish for itself: two days.
     */
    private const val STOCK_LIFETIME = 2 * 24 * 60 * 60_000L

    /**
     * How long a cook asks for a fish that nobody is selling yet.
     */
    private val ASKING_TIME = 10.minutes

    /**
     * The fish that fighters eat, by raw id.
     */
    private val recipes = Food.entries.filter { it.raw in BotFisher.FISH }.associateBy { it.raw }

    private val milestones = recipes.values.sortedBy { it.lvl }
        .map { BotGoals.Step(it.lvl, it.name.lowercase()) }

    private val counted = WeakHashMap<World, Pair<Long, IntArray>>()

    /**
     * @return Whether the bot is one of the cooks. The answer only depends on its name and preferred skills.
     */
    fun isCook(bot: Bot): Boolean = bot.isRealBot() && !bot.isTemporary && !bot.isEventBot &&
        Skill.COOKING in bot.preferences.skills && chosen(bot.username.orEmpty()) && !BotFisher.isFisher(bot)

    internal fun chosen(username: String): Boolean = stableShare("cooking", username, "cook") < SHARE

    /**
     * @return Whether the bot is a cook with a lot of raw fish that is worth cooking, or with the coins for one.
     */
    fun isReady(bot: Bot): Boolean {
        if (!isCook(bot)) return false
        val worth = worthCooking(bot)
        val best = worth.firstOrNull() ?: return false
        return worth.any { bot.totalItemAmount(it.raw) >= BotSupplyLots.minimumLot(it.raw) } ||
            BotTools.coins(bot) >= bot.world.economy.getPrice(best.raw) * BotSupplyLots.minimumLot(best.raw)
    }

    /**
     * @return The next milestone, or `null` past the last one.
     */
    internal fun step(level: Int): BotGoals.Step? = milestones.firstOrNull { it.level > level }

    /**
     * @return Whether a catch of [raw] can end as a meal: the bot can cook it, or enough others online can. Always for a
     * catch that is no food for fighters.
     */
    fun cookable(bot: Bot, raw: Int): Boolean {
        val level = recipes[raw]?.lvl ?: return true
        if (bot.skill(Skill.COOKING).staticLevel >= level) return true
        val world = bot.world
        val tick = world.currentTick
        val levels = counted[world]?.takeIf { tick - it.first < COUNT_TICKS }?.second ?: IntArray(100).also { count ->
            for (other in world.players) {
                if (other is Bot) count[other.skill(Skill.COOKING).staticLevel.coerceIn(0, 99)]++
            }
            counted[world] = tick to count
        }
        return (level..99).sumOf { levels[it] } >= ENOUGH_COOKS
    }

    /**
     * What the experience of cooking one [food] is worth to a cook, in coins. A cook with few coins pays less for it, so
     * that a whole lot never costs it more than [MOST_LOSS] of what it owns.
     *
     * @return The coins, or `0.0` for everybody who is no cook.
     */
    fun experienceValue(bot: Bot, food: Food): Double =
        if (!isCook(bot)) 0.0 else minOf(food.exp * COINS_PER_EXPERIENCE, BotTools.coins(bot) * MOST_LOSS / LOT)

    /**
     * @return What cooking one raw fish brings a cook at the guide price of the meal, counting what it burns and the
     * experience it gains.
     */
    private fun value(bot: Bot, food: Food): Double {
        val cooking = bot.skill(Skill.COOKING)
        val level = minOf(cooking.level, cooking.staticLevel)
        return (bot.world.economy.getPrice(food.cooked) + experienceValue(bot, food)) *
            CookingSuccess.successRate(food, level, false)
    }

    /**
     * @return The fish worth buying raw at the guide prices, the best return first.
     */
    internal fun worthCooking(bot: Bot): List<Food> {
        val cooking = bot.skill(Skill.COOKING)
        val level = minOf(cooking.level, cooking.staticLevel)
        return recipes.values.filter { it.lvl <= level }.mapNotNull { food ->
            val raw = bot.world.economy.getPrice(food.raw)
            val value = value(bot, food)
            if (raw < 1L || value < raw) null else food to value / raw
        }.sortedByDescending { it.second }.map { it.first }
    }

    /**
     * @return The most a cook pays for one raw fish: what the meals bring after what it burns, and what the experience is
     * worth to it. [Long.MAX_VALUE] for anything else and for anybody else.
     */
    fun highestBid(bot: Bot, raw: Int): Long {
        val food = recipes[raw] ?: return Long.MAX_VALUE
        if (!isCook(bot)) return Long.MAX_VALUE
        val cooking = bot.skill(Skill.COOKING)
        if (food.lvl > minOf(cooking.level, cooking.staticLevel)) return Long.MAX_VALUE
        return value(bot, food).toLong()
    }

    /**
     * @return Cooking the raw fish that the bot owns, or `null` if it owns none that is worth it.
     */
    internal fun work(bot: Bot, level: Int, duration: Duration): BotScript? =
        worthCooking(bot).filter { bot.totalItemAmount(it.raw) > 0 }.firstNotNullOfOrNull { food ->
            BotProductionPlanner.select(bot, Skill.COOKING, level, true, duration, keyPrefix = "cook:${food.name}",
                aimStock = AimStock.OWNED)
        }

    /**
     * Goes for a lot of raw fish: to somebody who sells it, or else to ask for it.
     *
     * @return The trip and the fish that makes it worthwhile, or `null` when no fish is worth buying or the bot can do
     * neither.
     */
    internal fun supply(bot: Bot, duration: Duration): BotAimJobs.Supply? {
        val wanted = worthCooking(bot).map { it.raw }.filter { bot.canUseWantedItem(it) }
            .map { it to LOT }.filter { (id, target) -> bot.totalItemAmount(id) < BotSupplyLots.minimumLot(id) }
        if (wanted.isEmpty()) return null
        val deadline = System.currentTimeMillis() + minOf(duration, ASKING_TIME).inWholeMilliseconds
        val trip = wanted.firstNotNullOfOrNull { (id, target) ->
            TradeBotScript.buySpecific(bot, id, target, deadline)?.let { BotAimJobs.Supply(it, setOf(id)) }
        } ?: BotHerbalist.askFor(bot, wanted, deadline)
        if (trip != null) remember(bot, trip.items)
        return trip
    }

    /**
     * Remembers the raw fish that the bot is about to buy and has in stock, so that it cooks them and no sale takes them.
     */
    private fun remember(bot: Bot, buying: Set<Int>) {
        val memory = bot.memory ?: return
        val stock = worthCooking(bot).map { it.raw }.associateWith { id ->
            if (id in buying) LOT else minOf(bot.totalItemAmount(id), LOT) }.filterValues { it > 0 }
        val aim = if (memory.goals.aimSkill() == Skill.COOKING) memory.goals.aimTarget() else 0
        memory.supplies.remember(Skill.COOKING, bot.skill(Skill.COOKING).staticLevel, aim,
            stock.mapValues { (_, amount) -> Stock(1, amount) }, STOCK_LIFETIME)
    }
}
