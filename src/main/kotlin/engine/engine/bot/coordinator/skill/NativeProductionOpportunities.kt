package engine.bot.coordinator.skill

import api.bot.script.ProductionChainEconomics
import api.predef.ext.totalItemAmount
import api.bot.action.BotCombatActionHandler
import api.bot.action.trading.BotMerchantCapital
import api.bot.action.trading.NativeOutputDemand
import api.bot.script.InventoryBotScript
import api.bot.script.ProductionRecipe
import api.bot.zone.ProductionZones
import api.predef.SKILL_COOKING
import api.predef.SKILL_RUNECRAFTING
import api.predef.SKILL_SMITHING
import engine.bot.economy.BotProductionMetrics
import io.luna.game.model.World
import io.luna.game.model.mob.bot.Bot
import io.luna.util.RandomUtils
import java.util.WeakHashMap
import kotlin.math.ln1p
import kotlin.time.Duration

/**
 * Resolves prepared native buying visits against a shared shortlist of executable recipe entries.
 *
 * @author lare96
 */
internal object NativeProductionOpportunities {
    private data class Hint(val output: Int, val price: Long, val entry: ProductionCatalogue.Entry)
    private data class Snapshot(val tick: Long, val hints: List<Hint>)
    private val snapshots = WeakHashMap<World, Snapshot>()

    private fun hints(world: World): List<Hint> {
        val tick = world.currentTick
        val saved = snapshots[world]
        if (saved?.tick == tick) return saved.hints
        val hints = NativeOutputDemand.candidateIds(world).take(16).flatMap { output ->
            val price = NativeOutputDemand.peakPrice(world, output)
            ProductionCatalogue.byOutput[output].orEmpty().asSequence().filter { it.skill != SKILL_RUNECRAFTING }
                .take(4).map { Hint(output, price, it) }.toList()
        }.sortedByDescending { it.price }.take(24)
        snapshots[world] = Snapshot(tick, hints)
        return hints
    }

    /** How many recipes for buy offers one look describes. */
    private const val MAX_ORDER_HINTS = 16

    /** How many of them a bot tries to plan, when the first do not work out. */
    private const val MAX_ORDER_TRIES = 4

    /**
     * What can be made for the buy offers of the exchange, the offers that are worth the most first. Each bot starts
     * elsewhere in the list, so that they do not all look at the same ones.
     */
    private fun orderHints(bot: Bot): List<Hint> {
        val hints = NativeOutputDemand.exchangeBids(bot).entries
            .sortedByDescending { it.value.price * it.value.quantity }
            .flatMap { (output, bid) ->
                ProductionCatalogue.byOutput[output].orEmpty().asSequence().filter { it.skill != SKILL_RUNECRAFTING }
                    .take(4).map { Hint(output, bid.price.toLong(), it) }.toList()
            }
        if (hints.isEmpty()) return hints
        val start = Math.floorMod(bot.usernameHash xor bot.world.currentTick, hints.size.toLong()).toInt()
        // Those that the bot owns something for come first, as they are the ones that it can make without buying.
        return (hints.subList(start, hints.size) + hints.subList(0, start)).sortedByDescending { hint ->
            hint.entry.inputs.any { bot.totalItemAmount(it) > 0 }
        }
    }

    /** The last look of a decision, which takes it up again when it starts what it chose. */
    private var lastLook: Triple<Bot, Pair<Long, Boolean>, Map<Hint, Double>>? = null

    private fun choices(bot: Bot, ordersOnly: Boolean): Map<Hint, Double> {
        val key = bot.world.currentTick to ordersOnly
        lastLook?.takeIf { it.first === bot && it.second == key }?.let { return it.third }
        return look(bot, ordersOnly).also { lastLook = Triple(bot, key, it) }
    }

    private fun look(bot: Bot, ordersOnly: Boolean): Map<Hint, Double> =
        scored(bot, (if (ordersOnly) emptyList() else hints(bot.world)).asSequence()
            .filter { BotCombatActionHandler.mayGainExperience(bot, it.entry.skill) }.take(8)) +
            // Each decision looks at a few of them, and the next one of the bot starts elsewhere.
            scored(bot, orderHints(bot).asSequence()
                .filter { BotCombatActionHandler.mayGainExperience(bot, it.entry.skill) }.take(MAX_ORDER_HINTS),
                prepared = true)

    /** What the materials of a recipe cost at their prices. */
    private fun materialCost(bot: Bot, recipe: ProductionRecipe): Double = recipe.materials.entries.sumOf { (id, count) ->
        bot.world.economy.getPrice(id).coerceAtLeast(1L).toDouble() * count
    } + recipe.coinCost

    /**
     * The cheapest way to the product of a recipe, when some of its materials are made first, such as jewellery that is
     * smithed, strung and then enchanted. It is the recipe itself when the bot can make none of them.
     */
    private fun cheapestPath(bot: Bot, entry: ProductionCatalogue.Entry,
                             recipe: ProductionRecipe): Pair<Double, Double> =
        paths(bot, recipe).minByOrNull { materialCost(bot, it.first) }
            ?.let { materialCost(bot, it.first) to it.second }
            ?: (materialCost(bot, recipe) to BotProductionPlanner.processingTicks(recipe))

    /** The ways to the product of a recipe that the bot has the levels for: what each uses and how long it takes. */
    private fun paths(bot: Bot, recipe: ProductionRecipe): List<Pair<ProductionRecipe, Double>> =
        ProductionRecipePaths.forRecipe(recipe, { it.describe(bot) }, allowOtherSkills = true)
            .filter { path -> path.all { it.recipe.level <= bot.skill(it.recipe.skill).level } }
            .mapNotNull { path ->
                val whole = ProductionChainEconomics.aggregate(path) ?: return@mapNotNull null
                whole to path.sumOf { BotProductionPlanner.processingTicks(it.recipe) * it.operations }
            }

    /** @param prepared If materials that the bot makes itself count at what they are made of. */
    private fun scored(bot: Bot, hints: Sequence<Hint>, prepared: Boolean = false): Map<Hint, Double> = hints
        .mapNotNull { hint ->
            val recipe = hint.entry.describe(bot) ?: return@mapNotNull null
            if (recipe.level > bot.skill(recipe.skill).level || recipe.valuedProducts.keys != setOf(hint.output))
                return@mapNotNull null
            val revenue = hint.price.toDouble() * recipe.valuedProducts.getValue(hint.output) * recipe.productProbability
            var cost = materialCost(bot, recipe)
            var ticks = BotProductionPlanner.processingTicks(recipe).toDouble()
            if (prepared && revenue <= cost) cheapestPath(bot, hint.entry, recipe).let { (cheaper, steps) ->
                cost = cheaper
                ticks = steps
            }
            val score = (revenue - cost) / (ticks + overhead(bot, recipe) / 8.0)
            if (score > 0.0 && score.isFinite()) hint to score else null
        }.take(4).toMap()

    fun merchantHint(bot: Bot, ordersOnly: Boolean = false): Double =
        choices(bot, ordersOnly).values.maxOrNull() ?: 0.0

    /**
     * Starts one target-specific native quote without opening several competing plans.
     */
    fun merchantScript(bot: Bot, duration: Duration, ordersOnly: Boolean = false): InventoryBotScript? {
        val weights = choices(bot, ordersOnly).mapValues { (hint, score) ->
            val skill = hint.entry.skill
            val preferred = if (skill in bot.preferences.skills) 1.5 else 1.0
            val familiar = BotProductionMetrics.latestDecision(bot)?.skill == skill
            ln1p(score) * preferred * if (familiar) 1.25 else 1.0
        }.toMutableMap()
        if (weights.isEmpty()) return null
        // Work for hand buyers chooses before it looks at the capital, as both draw random numbers.
        val chosen = if (ordersOnly) null else RandomUtils.weightedRoll(weights) ?: return null
        val capital = BotMerchantCapital.snapshot(bot)
        // A bot that holds much stock or is short of coins buys nothing. What it makes of its own materials for a buy
        // offer is sold at once, so it may still do that.
        val buysNothing = capital.stockHeavy || capital.cashRecovery
        if (capital.busy || buysNothing && !ordersOnly) return null
        if (buysNothing) weights.keys.retainAll { ownsMaterials(bot, it) }
        var tries = 0
        while (weights.isNotEmpty() && tries++ < if (ordersOnly) MAX_ORDER_TRIES else 1) {
            val selected = chosen ?: RandomUtils.weightedRoll(weights) ?: return null
            val skill = selected.entry.skill
            BotProductionPlanner.select(bot, skill, bot.skill(skill).staticLevel, false, duration,
                finalFood = selected.output.takeIf { skill == SKILL_COOKING && CookingProductionPaths.isFood(it) },
                merchantOutput = selected.output,
                maximumCoinsLimit = if (buysNothing) 0L else capital.electiveCoins)?.let { return it }
            weights.remove(selected)
        }
        return null
    }

    /** If the bot owns what one product uses up, of the recipe itself or of one that it makes the parts for. */
    private fun ownsMaterials(bot: Bot, hint: Hint): Boolean {
        val recipe = hint.entry.describe(bot) ?: return false
        fun owns(recipe: ProductionRecipe) = recipe.materials.all { (id, amount) -> bot.totalItemAmount(id) >= amount }
        return owns(recipe) || paths(bot, recipe).any { owns(it.first) }
    }

    /**
     * Accounts for the bank trip and distance to a suitable native workstation.
     */
    fun overhead(bot: Bot, recipe: ProductionRecipe): Double {
        val stations = when (recipe.skill) {
            SKILL_COOKING -> ProductionZones.RANGES
            SKILL_SMITHING -> if (recipe.key.startsWith("smelt:")) ProductionZones.FURNACES else ProductionZones.ANVILS
            else -> emptyList()
        }
        val distance = stations.minOfOrNull { it.inside.computeLongestDistance(bot.position) } ?: 36
        return 25.0 + distance.coerceIn(0, 160) * 0.6
    }
}
