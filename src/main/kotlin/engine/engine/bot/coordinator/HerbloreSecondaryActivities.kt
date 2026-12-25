package engine.bot.coordinator

import api.bot.action.trading.GatheringLiquidity
import api.bot.action.trading.NativeOutputDemand
import api.bot.action.trading.ProfitGatheringDemand
import api.bot.script.BotScript
import api.bot.script.BotScript.ActionSafety
import api.bot.script.ProfitGatheringGoal
import api.bot.script.findsDangerous
import api.bot.script.recentEscape
import api.bot.zone.SubZone
import api.predef.SKILL_HERBLORE
import api.predef.herblore
import engine.bot.coordinator.skill.BotProductionPlanner
import engine.controllers.Controllers.inWilderness
import game.bot.scripts.CollectGroundItemBotScript
import game.bot.scripts.skills.GrindIngredientBotScript
import game.bot.scripts.trading.BuyHerbloreSecondaryBotScript
import game.skill.herblore.grindIngredient.Ingredient
import game.skill.herblore.makePotion.FinishedPotion
import game.skill.herblore.makeUnfPotion.UnfPotion
import game.skill.herblore.identifyHerb.Herb
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.brain.BotActivity
import io.luna.util.RandomUtils
import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/**
 * Schedules secondary supplies through the existing shop, ground pickup and grinding actions.
 * Personal work banks wanted stock in bounded trips. Profit work uses native sale planning.
 *
 * @author lare96
 */
internal object HerbloreSecondaryActivities {
    private const val GRIND_BATCH = 27
    private const val GATHER_STOCK_CAP = 56

    /**
     * The most time a trip to a place takes: both ways, the gathering, and waiting for spawns that others took.
     */
    private val COLLECTION_TIME = 25.minutes
    private const val EYE_OF_NEWT = 221
    private const val SNAPE_GRASS = 231
    private const val RED_SPIDERS_EGGS = 223
    private const val WHITE_BERRIES = 239

    /**
     * What a trip to a place far from any bank brings home.
     */
    private const val INVENTORY = 28

    /**
     * How much of an ordinary supply a bot likes to own, whatever its configured target.
     */
    private const val SMALL_RESERVE = 14
    private val chocolate = Ingredient.CHOCOLATE_DUST
    val shopSecondaries = setOf(EYE_OF_NEWT, chocolate.newId)
    private val potionsBySecondary = FinishedPotion.entries.groupBy { it.secondary }

    /**
     * One spot with a number of spawns, and how strong a bot has to be for the monsters around it.
     *
     * @author cbartram
     */
    internal data class Place(val zone: SubZone, val spawns: Int, val minimumCombat: Int = 0)

    /**
     * A placed, repeatable supply and the size of one visit.
     *
     * @author lare96
     */
    internal data class Source(val id: Int, val places: List<Place>, val batch: Int, val ticksPerItem: Double)

    internal val sources = listOf(
        Source(SNAPE_GRASS, listOf(
            Place(SubZone.CRAFTING_GUILD_SNAPE_GRASS, 3),
            // Rock crabs wake for everybody who steps next to them, and the hobgoblins hunt up to combat level 56.
            Place(SubZone.WATERBIRTH_SNAPE_GRASS, 7, minimumCombat = 30),
            Place(SubZone.WATERBIRTH_SNAPE_GRASS_NORTH_WEST, 6, minimumCombat = 30),
            Place(SubZone.WATERBIRTH_SNAPE_GRASS_SOUTH_WEST, 3, minimumCombat = 45),
            Place(SubZone.WATERBIRTH_SNAPE_GRASS_MIDDLE, 4, minimumCombat = 45)), INVENTORY, 20.0),
        // Combat-level aggression stops above twice a deadly red spider's combat level.
        Source(RED_SPIDERS_EGGS, listOf(
            Place(SubZone.VARROCK_SEWERS_SPIDER_EGGS, 2, minimumCombat = 69),
            Place(SubZone.ISAFDAR_SPIDER_NEST, 6, minimumCombat = 69)), INVENTORY, 35.0),
        Source(WHITE_BERRIES, listOf(Place(SubZone.ISAFDAR_WHITE_BERRIES, 1, minimumCombat = 20)), INVENTORY, 26.0),
        Source(chocolate.id, listOf(Place(SubZone.WEST_VARROCK_TREES, 1)), 4, 100.0)
    )
    private val gathered = sources.filter { it.batch == INVENTORY }.mapTo(HashSet()) { it.id }

    /**
     * Adds a small personality-based reserve to the configured wanted quantity. What grows far away is wanted by the
     * inventory, and more of it while brewers ask for some that nobody is bringing.
     */
    fun personalTarget(bot: Bot, id: Int): Int {
        val configured = bot.preferences.getWantedItem(id)?.target() ?: 0
        val explicit = bot.preferences.getExplicitWantedItem(id)?.target() ?: 0
        val reserve = potionReserve(bot, id)
        val ordinary = minOf(configured, if (id in gathered) INVENTORY else SMALL_RESERVE)
        val wanted = if (bot.preferences.isMerchant) maxOf(configured, reserve)
            else maxOf(explicit, reserve, ordinary, if (id in gathered) minOf(ordinary + asked(bot, id), GATHER_STOCK_CAP) else 0)
        if (wanted <= 0) return 0
        val affinity = if (bot.preferences.isMerchant) 1.0
            else (bot.preferences.activities[BotActivity.MERCHANTING]?.takeIf { it.isFinite() } ?: 0.0).coerceIn(0.0, 1.0)
        val surplusBasisPoints = (500 * affinity).roundToInt() + if (bot.preferences.isSkiller) 500 else 0
        val surplus = wanted.toLong() * surplusBasisPoints / 10_000
        return (wanted + surplus).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }

    /**
     * What brewers in the markets ask for beyond the stock on offer and on its way.
     */
    private fun asked(bot: Bot, id: Int): Int = NativeOutputDemand.depth(bot, id).maxOfOrNull { it.quantity } ?: 0

    private fun potionReserve(bot: Bot, id: Int): Int {
        val level = bot.herblore.staticLevel
        return potionsBySecondary[id].orEmpty().asSequence().filter { it.level <= level }.map { it.unf }
            .distinct().sumOf { unfinished ->
                val preparation = UnfPotion.entries.firstOrNull { it.id == unfinished && it.level <= level }
                val clean = preparation?.let { ProfitGatheringGoal.physical(bot, it.herb) } ?: 0L
                val dirty = preparation?.let { recipe -> Herb.entries.firstOrNull {
                    it.identified == recipe.herb && it.level <= level
                } }?.let { ProfitGatheringGoal.physical(bot, it.id) } ?: 0L
                ProfitGatheringGoal.physical(bot, unfinished) + clean + dirty
            }.coerceAtMost(100L).toInt()
    }

    fun general(bot: Bot, duration: Duration): BotScript? {
        if (!canWork(bot)) return null
        val time = minOf(duration, 15.minutes)
        for (ingredient in Ingredient.entries.shuffled()) {
            val missing = deficit(bot, ingredient.newId)
            if (missing < 1) continue
            val output = ProfitGatheringGoal.physical(bot, ingredient.newId)
            val target = (output + minOf(missing, GRIND_BATCH)).toInt()
            GrindIngredientBotScript(bot, ingredient, time, stockTarget = target,
                rawReserve = potionReserve(bot, ingredient.id)).takeIf { it.isEligible() }?.let { return it }
        }
        return buildList<BotScript> {
            for (source in availableSources(bot)) {
                val wanted = personalTarget(bot, source.id)
                val target = if (source.id == chocolate.id &&
                    ProfitGatheringGoal.physical(bot, Ingredient.PESTLE_AND_MORTAR) > 0)
                    maxOf(wanted, deficit(bot, chocolate.newId)) else wanted
                val stock = ProfitGatheringDemand.owned(bot, source.id)
                if (stock >= target) continue
                // The way is the long part, so whoever goes fills its inventory.
                val missing = if (source.id in gathered) maxOf(target, GATHER_STOCK_CAP) - stock else target - stock
                add(collection(bot, source, stock.toInt() + minOf(source.batch.toLong(), missing).toInt(), duration))
            }
            for (id in shopSecondaries) {
                val target = personalTarget(bot, id)
                if (deficit(bot, id, target) <= 0) continue
                BuyHerbloreSecondaryBotScript.candidate(bot, id, target)?.let(::add)
            }
        }.randomOrNull()
    }

    fun profit(bot: Bot, duration: Duration): BotScript? {
        if (!canWork(bot)) return null
        val candidates = listOf<() -> BotScript?>(
            { profitableCollection(bot, duration) },
            { profitableGrinding(bot, minOf(duration, 15.minutes)) }
        )
        return candidates.shuffled().firstNotNullOfOrNull { it() }
    }

    /**
     * Fetches an inventory of an ingredient the brewer has run out of, or `null` if none of [missing] grows anywhere.
     *
     * @param missing The ids the brewer lacks.
     */
    fun forBrewer(bot: Bot, missing: Set<Int>, duration: Duration): CollectGroundItemBotScript? {
        if (gathered.none { it in missing } || !canWork(bot)) return null
        val source = availableSources(bot).filter { it.id in gathered && it.id in missing }.randomOrNull() ?: return null
        val stock = ProfitGatheringDemand.owned(bot, source.id)
        return if (stock >= GATHER_STOCK_CAP) null
            else collection(bot, source, stock.toInt() + minOf(source.batch, (GATHER_STOCK_CAP - stock).toInt()), duration)
    }

    /**
     * Gathers for a funded buyer, or while the markets are short of something that brewers use.
     */
    private fun profitableCollection(bot: Bot, duration: Duration): BotScript? {
        val time = minOf(duration, COLLECTION_TIME)
        val candidates = availableSources(bot).mapNotNull { source ->
            val stock = ProfitGatheringDemand.owned(bot, source.id)
            if (stock >= GATHER_STOCK_CAP) return@mapNotNull null
            val quote = GatheringLiquidity.ordinaryOrShortage(bot, source.id, source.ticksPerItem, marketOnly = true,
                allowShortage = source.id in gathered)?.takeIf { it.quantity > 0 } ?: return@mapNotNull null
            val batch = minOf(source.batch, (GATHER_STOCK_CAP - stock).toInt(), quote.quantity)
            source to quote.copy(quantity = batch, score = quote.score * batch / quote.quantity)
        }.toMap()
        val source = ProfitGatheringDemand.select(bot, candidates) ?: return null
        val quote = candidates.getValue(source)
        val target = (ProfitGatheringGoal.physical(bot, source.id) + quote.quantity).toInt()
        return collection(bot, source, target, time).also {
            it.profitGathering = if (quote.shortage == null) ProfitGatheringGoal.create(bot, quote, time)
                else ProfitGatheringGoal.restock(bot, quote, 0, quote.quantity, time)
        }
    }

    private fun profitableGrinding(bot: Bot, duration: Duration): BotScript? {
        val level = bot.herblore.staticLevel
        return Ingredient.entries.shuffled().firstNotNullOfOrNull { ingredient ->
            if (potionReserve(bot, ingredient.id) > 0 ||
                !GrindIngredientBotScript(bot, ingredient, duration).isEligible()) return@firstNotNullOfOrNull null
            BotProductionPlanner.select(bot, SKILL_HERBLORE, level, training = false, duration = duration,
                keyPrefix = "grind:${ingredient.name}", merchantOutput = ingredient.newId,
                maximumCoinsLimit = 0L, directOnly = true)
        }
    }

    private fun availableSources(bot: Bot) = sources.filter { places(bot, it).isNotEmpty() }

    /**
     * Where the bot can go for a supply: strong enough, let in, and with no bad memory of the place.
     */
    internal fun places(bot: Bot, source: Source): List<Place> = source.places.filter {
        bot.combatLevel >= it.minimumCombat && it.zone.entryBlocker(bot) == null && !bot.findsDangerous(it.zone) &&
            bot.recentEscape?.avoids(it.zone) != true
    }

    /**
     * Chooses one of the [places]. Each spawn feeds one collector at a time, so places with many spawns and few people
     * are preferred.
     */
    internal fun choosePlace(places: List<Place>, visitors: (SubZone) -> Int): Place? =
        RandomUtils.weightedRoll(places.associateWith { it.spawns.toDouble() / (1 + visitors(it.zone)) })

    private fun visitors(bot: Bot, zone: SubZone): Int =
        bot.world.locator.findPlayers(zone.area.centerPosition, zone.area.tileRadius) { it !== bot && it.position in zone.area }.size

    private fun collection(bot: Bot, source: Source, target: Int, duration: Duration): CollectGroundItemBotScript {
        val place = requireNotNull(choosePlace(places(bot, source)) { visitors(bot, it) })
        return CollectGroundItemBotScript(bot, source.id, target, minOf(duration, COLLECTION_TIME),
            mutableListOf(place.zone), persistentOnly = true)
    }

    private fun canWork(bot: Bot) = ActionSafety.NON_COMBAT.allows(bot) && !bot.inWilderness()

    private fun deficit(bot: Bot, id: Int, target: Int = personalTarget(bot, id)) =
        (target - ProfitGatheringDemand.owned(bot, id)).coerceAtLeast(0).toInt()
}
