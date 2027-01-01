package api.bot.script

import api.bot.action.BotExchangeStock
import api.bot.action.BotSupplySources
import api.bot.action.trading.BotExchangeBook
import api.bot.action.trading.BotMarketCooldown
import api.bot.action.trading.BotMarketExperience
import api.bot.action.trading.BotMarketplace
import api.bot.action.trading.BotSupplyLots
import api.bot.action.trading.BotTradeManager
import api.bot.action.trading.BotTradePrice
import api.bot.action.trading.BotTradePurpose
import api.bot.action.trading.HerbloreStock
import api.bot.isRealBot
import api.predef.ext.canUseWantedItem
import api.predef.ext.totalItemAmount
import api.predef.herblore
import engine.bot.coordinator.HerbloreSecondaryActivities
import engine.bot.coordinator.MerchantingCoordinator
import engine.bot.coordinator.skill.BotAimJobs
import engine.exchange.OfferState
import engine.exchange.OfferType
import game.bot.scripts.skills.HerbGatheringScript
import game.bot.scripts.trading.TradeBotScript
import game.skill.farming.herb.HerbSeed
import game.skill.herblore.grindIngredient.Ingredient
import game.skill.herblore.identifyHerb.Herb
import game.skill.herblore.makePotion.FinishedPotion
import game.skill.herblore.makeUnfPotion.UnfPotion
import io.luna.Luna
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.SkillSet
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.memory.BotSupplyMemory.Stock
import java.util.Locale
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/**
 * Follows a stable share of the Herblore accounts from their first potion to prayer potions and beyond.
 *
 * A herbalist works on one milestone at a time and wants the ingredients of the whole step at once, so that it can
 * collect them from several sellers over days. What it wants is never for sale. Past [PRAYER_LEVEL] it brews prayer
 * potions while the ingredients can be had, keeps a few and leaves the rest to the ordinary selling rules.
 *
 * @author cbartram
 */
object BotHerbalist {

    /**
     * The Herblore level of prayer potions, up to which a herbalist does not aim for anything else.
     */
    const val PRAYER_LEVEL = 38

    /**
     * The recipe key of prayer potions in the production catalogue.
     */
    val PRAYER_RECIPE = "potion:${FinishedPotion.PRAYER_POTION.name}"

    /**
     * How many of a hundred accounts that prefer Herblore are herbalists: about 85 in a world of 1,900 accounts.
     */
    private const val SHARE = 22

    /**
     * How many prayer potions a herbalist collects ingredients for, which is about two inventories.
     */
    private const val PRAYER_BREWS = 28

    /**
     * How many prayer potions stay in the bank.
     */
    private const val KEPT_POTIONS = 4

    /**
     * The most of one ingredient a step asks for.
     */
    private const val MOST_BREWS = 100

    /**
     * How long a basket is remembered, in milliseconds. It is worked out again long before that.
     */
    private const val BASKET_LIFETIME = 4 * 24 * 60 * 60_000L

    /**
     * How long a herbalist asks for one ingredient that nobody is selling yet.
     */
    private val ASKING_TIME = 10.minutes

    private val milestones = listOf(BotGoals.Step(8, "strength potions"), BotGoals.Step(26, "energy potions"),
        BotGoals.Step(PRAYER_LEVEL, "prayer potions"), BotGoals.Step(45, "super attack potions"),
        BotGoals.Step(55, "super strength potions"), BotGoals.Step(63, "super restore potions"))

    /**
     * One potion worth training on, from the level at which its grimy herb can be identified too. Those up to
     * [PRAYER] are shopped for. The later ones are only brewed from what the bot comes by.
     */
    internal enum class Brew(val potion: FinishedPotion, val unfinished: UnfPotion, val herb: Herb) {
        ATTACK(FinishedPotion.ATTACK_POTION, UnfPotion.GUAM, Herb.GUAM_LEAF),
        STRENGTH(FinishedPotion.STRENGTH_POTION, UnfPotion.TARROMIN, Herb.TARROMIN),
        ENERGY(FinishedPotion.ENERGY_POTION, UnfPotion.HARRALANDER, Herb.HARRALANDER),
        PRAYER(FinishedPotion.PRAYER_POTION, UnfPotion.RANARR, Herb.RANARR_WEED),
        SUPER_ATTACK(FinishedPotion.SUPER_ATTACK, UnfPotion.IRIT, Herb.IRIT_LEAF),
        SUPER_STRENGTH(FinishedPotion.SUPER_STRENGTH, UnfPotion.KWUARM, Herb.KWUARM),
        SUPER_RESTORE(FinishedPotion.SUPER_RESTORE, UnfPotion.SNAPDRAGON, Herb.SNAPDRAGON);

        val level = maxOf(potion.level, unfinished.level, herb.level)

        /**
         * What the secondary is ground from, if it is.
         */
        val raw = Ingredient.entries.firstOrNull { it.newId == potion.secondary }?.id

        /**
         * The herb in every form, the most prepared one first.
         */
        val herbs = listOf(unfinished.id, herb.identified, herb.id)

        /**
         * The secondary, ground and not.
         */
        val secondaries = listOfNotNull(potion.secondary, raw)
    }

    /**
     * Whether the bot is one of the herbalists. The answer only depends on its name and preferred skills.
     */
    fun isHerbalist(bot: Bot): Boolean = bot.isRealBot() && !bot.isTemporary && !bot.isEventBot &&
        Skill.HERBLORE in bot.preferences.skills && chosen(bot.username.orEmpty())

    internal fun chosen(username: String): Boolean {
        val name = username.lowercase(Locale.ROOT).replace('_', ' ').trim()
        return name.isNotEmpty() && Math.floorMod("herblore:$name:brewer".hashCode(), 100) < SHARE
    }

    /**
     * Whether the bot is a herbalist on its way to prayer potions.
     */
    fun isLearning(bot: Bot): Boolean = isHerbalist(bot) && bot.herblore.staticLevel < PRAYER_LEVEL

    /**
     * Whether the bot is a herbalist that can make prayer potions.
     */
    fun brewsPrayer(bot: Bot): Boolean = isHerbalist(bot) && bot.herblore.staticLevel >= PRAYER_LEVEL

    /**
     * Whether the bot is a herbalist with a lot of both ranarr and snape grass for prayer potions. That is reason enough
     * to leave whatever else it was aiming for. One of them alone is not, since nobody may be selling the other.
     */
    fun plansPrayer(bot: Bot): Boolean = brewsPrayer(bot) &&
        listOf(Brew.PRAYER.herbs, Brew.PRAYER.secondaries).all { forms ->
            forms.sumOf { bot.totalItemAmount(it) } >= BotSupplyLots.minimumLot(forms.last())
        }

    private val waterPotions by lazy { UnfPotion.entries.mapTo(HashSet()) { it.id } }

    /**
     * The next milestone, or `null` past the last one.
     */
    internal fun step(level: Int): BotGoals.Step? = milestones.firstOrNull { it.level > level }

    /**
     * The level up to which it makes sense to stock the current recipes: the next milestone, or a later potion that
     * starts in a vial of water.
     */
    fun stockLevel(level: Int): Int = step(level)?.level
        ?: FinishedPotion.entries.filter { it.level > level && it.unf in waterPotions }
            .minOfOrNull { it.level } ?: 99

    /**
     * How many potions of each kind lead from [experience] to [target], always taking the best one known.
     *
     * @param multiplier How much more experience than the recipe's own a bot gains.
     */
    internal fun brews(experience: Double, target: Int, multiplier: Double): Map<Brew, Int> {
        val result = LinkedHashMap<Brew, Int>()
        if (multiplier <= 0.0) return result
        val goal = SkillSet.experienceForLevel(target)
        var current = experience
        while (current < goal && result.values.sum() < MOST_BREWS) {
            val level = SkillSet.levelForExperience(current.toInt())
            val brew = Brew.entries.last { it <= Brew.PRAYER && it.level <= level }
            result.merge(brew, 1, Int::plus)
            current += brew.potion.exp * multiplier
        }
        return result
    }

    /**
     * The ingredients of the bot's current step as total ownership, from what it owns already and still lacks.
     */
    internal fun basket(bot: Bot): Map<Int, Int> {
        val level = bot.herblore.staticLevel
        val brews = if (level >= PRAYER_LEVEL) mapOf(Brew.PRAYER to PRAYER_BREWS) else
            brews(bot.herblore.experience, stockLevel(level), Luna.settings().bots().experienceMultiplier())
        val basket = HashMap<Int, Int>()
        val owned = { id: Int -> bot.totalItemAmount(id) }
        var water = 0
        for ((brew, potions) in brews) {
            // Nobody sells less than a lot, so a step of two or three potions still asks for one.
            val count = maxOf(potions, BotSupplyLots.minimumLot(brew.herb.id))
            water += (count - owned(brew.unfinished.id)).coerceAtLeast(0)
            for ((id, amount) in cover(count, brew.herbs, brew.herbs.drop(1), owned) +
                cover(count, brew.secondaries, brew.secondaries, owned)) basket.merge(id, amount, Int::plus)
        }
        if (water > 0) basket[UnfPotion.VIAL_OF_WATER] = water
        return basket
    }

    /**
     * Covers a need for one ingredient that comes in several forms. Owned forms are kept in the order given, and
     * whatever is still open may be bought in any of the [wanted] ones.
     */
    internal fun cover(need: Int, forms: List<Int>, wanted: List<Int>, owned: (Int) -> Int): Map<Int, Int> {
        val result = HashMap<Int, Int>()
        var open = need
        for (id in forms) {
            val kept = minOf(owned(id), open)
            if (kept > 0) result[id] = kept
            open -= kept
        }
        if (open > 0) wanted.forEach { result.merge(it, open, Int::plus) }
        return result
    }

    /**
     * Remembers the basket of the current step, which shopping, supply visits and the sale reserves all read. Called
     * again whenever the bot plans purchases, so that neither used ingredients nor other forms of a herb it just bought
     * are bought once more.
     *
     * @return Whether the bot is a herbalist, whose Herblore supplies are up to this class.
     */
    fun remember(bot: Bot): Boolean {
        if (!isHerbalist(bot)) return false
        val memory = bot.memory ?: return false
        val basket = basket(bot).filterKeys { bot.canUseWantedItem(it) }
        if (basket.isEmpty()) {
            memory.supplies.forget(Skill.HERBLORE)
            return true
        }
        val aim = if (memory.goals.aimSkill() == Skill.HERBLORE) memory.goals.aimTarget() else 0
        memory.supplies.remember(Skill.HERBLORE, bot.herblore.staticLevel, aim,
            basket.mapValues { (_, amount) -> Stock(1, amount) }, BASKET_LIFETIME)
        return true
    }

    /**
     * What a herbalist keeps besides its basket: a few prayer potions, and the ingredients it owns of prayer potions and
     * of the potions its later milestones are about.
     */
    fun reserves(bot: Bot): Map<Int, Int> {
        if (!isHerbalist(bot)) return emptyMap()
        val reserves = hashMapOf(Brew.PRAYER.potion.id to KEPT_POTIONS)
        val level = bot.herblore.staticLevel
        val owned = { id: Int -> bot.totalItemAmount(id) }
        for (brew in Brew.entries) {
            if (brew < Brew.PRAYER || brew > Brew.PRAYER && brew.level > stockLevel(level)) continue
            for (forms in listOf(brew.herbs, brew.secondaries))
                cover(PRAYER_BREWS, forms, emptyList(), owned).forEach { (id, amount) -> reserves.merge(id, amount, ::maxOf) }
        }
        return reserves
    }

    /**
     * The most a herbalist pays for an ingredient of its basket, and a herb farmer for a seed, so that it can afford what
     * herb merchants ask on top of the guide price. The seller's price counts in the end, this is only the limit. A cook
     * pays no more for raw fish than the meals and the experience are worth to it ([BotCook.highestBid]).
     *
     * @param ordinary What the bot would pay for anything else.
     */
    fun highestBid(bot: Bot, id: Int, guide: Long, ordinary: Long): Long =
        if (guide > 0L && id in HerbloreStock &&
            (isHerbalist(bot) || HerbSeed.lookup(id) != null && BotHerbFarmer.isHerbFarmer(bot)))
            maxOf(ordinary, guide + guide / 2) else minOf(ordinary, BotCook.highestBid(bot, id))

    /**
     * Goes for one missing ingredient of the basket: to somebody who is selling it, or else to monsters that drop herbs, to
     * a place where the ingredient grows, or to a market to ask for what no shop has.
     *
     * @return The trip and the items that make it worthwhile, or `null` when nothing is missing or the bot can do neither.
     */
    fun supply(bot: Bot, duration: Duration): BotAimJobs.Supply? {
        if (!remember(bot)) return null
        val now = System.currentTimeMillis()
        val missing = basket(bot).entries.filter { (id, target) -> bot.totalItemAmount(id) < target && bot.canUseWantedItem(id) }
            .shuffled()
        if (missing.isEmpty()) return null
        val deadline = now + minOf(duration, ASKING_TIME).inWholeMilliseconds
        for ((id, target) in missing)
            TradeBotScript.buySpecific(bot, id, target, deadline)?.let { return BotAimJobs.Supply(it, setOf(id)) }
        val gathering = if (missing.any { isHerb(it.key) }) HerbGatheringScript.profitCandidate(bot, duration) else null
        val collecting = HerbloreSecondaryActivities.forBrewer(bot, missing.mapTo(HashSet()) { it.key }, duration)
        val asking = askFor(bot, missing.map { it.key to it.value }, deadline)
        return listOfNotNull(gathering?.let { BotAimJobs.Supply(it, Herb.entries.mapTo(HashSet()) { herb -> herb.id }) },
            collecting?.let { BotAimJobs.Supply(it, it.stockTargets.keys) }, asking).randomOrNull()
    }

    /**
     * Asks for an ingredient that no shop has, herbs first. The bot has to be able to pay for a lot of it, and must not have
     * been shopping by hand in the last few minutes.
     *
     * While the exchange is open the bot mostly asks there: its offer waits for a seller, and the bot goes on with something
     * else. It does not stand in a market for what it has an offer for already.
     */
    internal fun askFor(bot: Bot, missing: List<Pair<Int, Int>>, deadline: Long): BotAimJobs.Supply? {
        if (!BotMarketCooldown.ready(bot, BotTradePurpose.BUY)) return null
        val scarce = missing.filter { (id, _) -> BotSupplySources.quote(bot, id, 1) == null }
        val (id, target) = scarce.firstOrNull { (id, _) -> isHerb(id) } ?: scarce.firstOrNull() ?: return null
        val guide = bot.world.economy.getPrice(id)
        if (guide < 1L) return null
        val price = highestBid(bot, id, guide,
            BotMarketExperience.buy(bot, id, BotTradePrice.computePriceStrategy(bot).applyBuy(guide)))
        val coins = BotTradeManager.computeBudgetedCoinOffer(bot, BotTradePurpose.BUY, id)?.item?.amount ?: 0
        if (coins < price * minOf(target - bot.totalItemAmount(id), BotSupplyLots.minimumLot(id))) return null
        if (BotExchangeBook.open(bot) && Math.random() < Luna.settings().exchange().botShare()) {
            if (BotExchangeStock.offers(bot).any {
                it.itemId == id && it.type == OfferType.BUY && it.state == OfferState.OPEN }) return null
            MerchantingCoordinator.buyingTrip(bot, id)?.let { return BotAimJobs.Supply(it, setOf(id)) }
        }
        return BotAimJobs.Supply(TradeBotScript(bot, BotTradePurpose.BUY, BotMarketplace.select(bot), ASKING_TIME,
            purchaseTarget = Item(id, target), purchasePrice = price, purchaseDeadline = deadline, asking = true), setOf(id))
    }

    /**
     * No shop sells herbs, so those are what a herbalist asks other traders for first.
     */
    private fun isHerb(id: Int): Boolean = Brew.entries.any { it.herb.id == id || it.herb.identified == id }
}
