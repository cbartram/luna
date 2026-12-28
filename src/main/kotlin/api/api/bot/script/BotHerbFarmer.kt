package api.bot.script

import api.attr.Attr
import api.bot.action.BotCombatActionHandler
import api.bot.action.trading.BotMarketCooldown
import api.bot.action.trading.BotSupplyLots
import api.bot.action.trading.BotTradeManager
import api.bot.action.trading.BotTradePurpose
import api.bot.action.trading.HerbloreStock
import api.bot.isRealBot
import api.bot.zone.SubZone
import api.predef.ext.canUseWantedItem
import api.predef.ext.totalItemAmount
import api.predef.farming
import api.predef.herblore
import api.predef.thieving
import engine.bot.coordinator.MerchantingCoordinator
import engine.bot.coordinator.skill.BotAimJobs
import engine.bot.coordinator.skill.BotProductionPlanner
import engine.bot.coordinator.skill.BotProductionPlanner.AimStock
import engine.bot.coordinator.skill.HerbRuns
import engine.bot.coordinator.skill.SkillingCoordinator
import game.bot.scripts.skills.MakeCompostBotScript
import game.bot.scripts.skills.PickpocketBotScript
import game.bot.scripts.trading.TradeBotScript
import game.skill.farming.compostBin.CompostBin
import game.skill.farming.compostBin.CompostBinType
import game.skill.farming.herb.HerbSeed
import game.skill.farming.patch.CompostType
import game.skill.thieving.pickpocketNpc.ThievingNpcType
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.brain.BotActivity
import io.luna.game.model.mob.bot.memory.BotSupplyMemory.Stock
import java.util.Locale
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/**
 * Keeps the herb patches of a stable share of the accounts in use, as [BotHerbalist] does for brewing. A bot can be both.
 *
 * A herb farmer learns Farming until it can plant ranarr. It goes around its patches whenever the herbs are ripe
 * ([HerbRuns]), collects seeds for the next trips in between, and brews or sells what it harvests.
 *
 * @author cbartram
 */
object BotHerbFarmer {

    /**
     * The Farming level of ranarr, up to which a herb farmer aims for Farming.
     */
    val RANARR_LEVEL = HerbSeed.RANARR.level

    /**
     * How many of a hundred accounts are herb farmers. Levels never fall, so an account that is one stays one.
     */
    private const val EXPERIENCED_SHARE = 35
    private const val INTERESTED_SHARE = 15
    private const val BEGUN_SHARE = 5

    /**
     * The Farming level that counts as experienced.
     */
    private const val EXPERIENCED = 20

    /**
     * How many seeds of one kind a farmer likes to own, enough for two trips.
     */
    private const val SEED_STOCK = 8

    /**
     * How many kinds of seeds a farmer shops for at a time.
     */
    private const val SEED_KINDS = 2

    /**
     * How long a farmer remembers what seeds it wants, in milliseconds. It is worked out again long before that.
     */
    private const val BASKET_LIFETIME = 4 * 24 * 60 * 60_000L

    /**
     * How long after the start of an errand for seeds or compost the next one may start, in milliseconds.
     */
    private const val RESTOCK_INTERVAL = 60 * 60_000L

    /**
     * How long after the start of a visit to a seller of seeds the next one may start, in milliseconds.
     */
    private const val SEED_VISIT_INTERVAL = 40 * 60_000L

    /**
     * How long a bot leaves its patches alone after a trip that failed for want of supplies, in milliseconds.
     */
    private const val RETRY_INTERVAL = 15 * 60_000L

    /**
     * How long one such errand takes at most.
     */
    private val ERRAND = 20.minutes

    private val milestones = listOf(BotGoals.Step(HerbSeed.GUAM.level, "guam herbs"),
        BotGoals.Step(HerbSeed.HARRALANDER.level, "harralander herbs"), BotGoals.Step(RANARR_LEVEL, "ranarr herbs"))

    private var Bot.nextRestock by Attr.long()
    private var Bot.nextSeedPurchase by Attr.long()
    private var Bot.nextTrip by Attr.long()

    /**
     * Whether the bot is one of the herb farmers. The answer only depends on its name, preferred skills and Farming level.
     */
    fun isHerbFarmer(bot: Bot): Boolean = bot.isRealBot() && !bot.isTemporary && !bot.isEventBot &&
        chosen(bot.username.orEmpty(), bot.farming.staticLevel, Skill.FARMING in bot.preferences.skills) &&
        BotCombatActionHandler.mayGainExperience(bot, Skill.FARMING)

    internal fun chosen(username: String, level: Int, likesFarming: Boolean): Boolean {
        val name = username.lowercase(Locale.ROOT).replace('_', ' ').trim()
        val share = when {
            level >= EXPERIENCED -> EXPERIENCED_SHARE
            likesFarming -> INTERESTED_SHARE
            level >= HerbSeed.GUAM.level -> BEGUN_SHARE
            else -> 0
        }
        return name.isNotEmpty() && Math.floorMod("farming:$name:herbs".hashCode(), 100) < share
    }

    /**
     * Whether the bot is a herb farmer that cannot plant ranarr yet.
     */
    fun isLearning(bot: Bot): Boolean = isHerbFarmer(bot) && bot.farming.staticLevel < RANARR_LEVEL

    /**
     * Whether the bot is a herb farmer that cannot plant any herb yet.
     */
    fun isBeginner(bot: Bot): Boolean = isHerbFarmer(bot) && bot.farming.staticLevel < HerbSeed.GUAM.level

    /**
     * Whether the bot is a herb farmer with patches to look after.
     */
    fun tendsPatches(bot: Bot): Boolean = isHerbFarmer(bot) && bot.farming.staticLevel >= HerbSeed.GUAM.level

    /**
     * Remembers that a trip ended before it began, because the bot could not get its supplies.
     */
    fun tripFailed(bot: Bot, now: Long = System.currentTimeMillis()) {
        bot.nextTrip = now + RETRY_INTERVAL
    }

    internal fun mayStartTrip(bot: Bot, now: Long = System.currentTimeMillis()): Boolean = now >= bot.nextTrip

    /**
     * The next milestone, or `null` past the last one.
     */
    internal fun step(level: Int): BotGoals.Step? = milestones.firstOrNull { it.level > level }

    /**
     * The seeds a farmer wants to own: the kinds brewers need most among those it can plant.
     */
    internal fun basket(bot: Bot): Map<Int, Int> = if (!tendsPatches(bot)) emptyMap() else
        HerbRuns.ranked(bot.farming.staticLevel).take(SEED_KINDS).associate { it.seedId to SEED_STOCK }

    /**
     * Remembers the seeds of the next trips, which shopping, supply visits and sellers all read.
     *
     * @return Whether the bot is a herb farmer with patches, whose Farming supplies are up to this class.
     */
    fun remember(bot: Bot): Boolean {
        val basket = basket(bot).filterKeys { bot.canUseWantedItem(it) }
        if (basket.isEmpty()) return false
        val memory = bot.memory ?: return false
        val aim = if (memory.goals.aimSkill() == Skill.FARMING) memory.goals.aimTarget() else 0
        memory.supplies.remember(Skill.FARMING, bot.farming.staticLevel, aim,
            basket.mapValues { (_, amount) -> Stock(1, amount) }, BASKET_LIFETIME)
        return true
    }

    /**
     * What a herb farmer never sells: seeds it can plant now or after its next milestone, and compost.
     */
    fun reserves(bot: Bot): Map<Int, Int> {
        if (!isHerbFarmer(bot)) return emptyMap()
        val level = bot.farming.staticLevel
        val reach = step(level)?.level ?: level
        return HerbSeed.entries.filter { it.level <= reach }.associate { it.seedId to SEED_STOCK } +
            mapOf(CompostType.SUPERCOMPOST.itemId to CompostBin.MAX_ITEMS, CompostType.COMPOST.itemId to SEED_STOCK)
    }

    /**
     * Goes for the seeds a farmer lacks: to somebody who is selling them, to the Master Farmers, or to a market to ask.
     *
     * @return The trip and the items that make it worthwhile, or `null` when nothing is missing or the bot can do neither.
     */
    fun supply(bot: Bot, duration: Duration): BotAimJobs.Supply? {
        if (!remember(bot)) return null
        val missing = basket(bot).filter { (id, target) -> bot.totalItemAmount(id) < target && bot.canUseWantedItem(id) }
        if (missing.isEmpty()) return null
        val time = minOf(duration, ERRAND)
        val deadline = System.currentTimeMillis() + time.inWholeMilliseconds
        for ((id, target) in missing)
            TradeBotScript.buySpecific(bot, id, target, deadline)?.let { return BotAimJobs.Supply(it, setOf(id)) }
        val stealing = if (stealsSeeds(bot)) BotAimJobs.Supply(PickpocketBotScript(bot, setOf(ThievingNpcType.MASTER_FARMER),
            time, mutableListOf(SubZone.DRAYNOR_MAIN), sellOnCompletion = false), HerbSeed.entries.mapTo(HashSet()) { it.seedId })
            else null
        return listOfNotNull(stealing, BotHerbalist.askFor(bot, missing.toList(), deadline)).randomOrNull()
    }

    /**
     * Visits somebody who is selling seeds right now, if the farmer owns too few for the patches that wait for them. Of
     * several kinds on offer it takes the one that brewers usually need most.
     *
     * @param patches How many patches there are to sow.
     */
    fun buySeeds(bot: Bot, patches: Int, now: Long = System.currentTimeMillis()): BotScript? {
        if (!tendsPatches(bot) || now < bot.nextSeedPurchase || plantableSeeds(bot) >= patches) return null
        val deadline = now + ERRAND.inWholeMilliseconds
        val visit = HerbRuns.ranked(bot.farming.staticLevel)
            .firstNotNullOfOrNull { TradeBotScript.buySpecific(bot, it.seedId, SEED_STOCK, deadline) } ?: return null
        bot.nextSeedPurchase = now + SEED_VISIT_INTERVAL
        return visit
    }

    private fun plantableSeeds(bot: Bot): Int =
        HerbSeed.entries.filter { it.level <= bot.farming.staticLevel }.sumOf { bot.totalItemAmount(it.seedId) }

    private fun stealsSeeds(bot: Bot): Boolean =
        minOf(bot.thieving.level, bot.thieving.staticLevel) >= ThievingNpcType.MASTER_FARMER.level &&
            BotCombatActionHandler.mayGainExperience(bot, Skill.THIEVING) && SkillingCoordinator.hasThievingFood(bot)

    /**
     * An errand for the next trips, while the herbs grow or because there is nothing to plant: seeds of any kind while
     * they do not last for two trips, then supercompost of the bot's own making, then the seeds it likes best. At most
     * one in [RESTOCK_INTERVAL].
     */
    fun restock(bot: Bot, now: Long = System.currentTimeMillis()): BotScript? {
        if (!tendsPatches(bot) || now < bot.nextRestock) return null
        val errand = (if (plantableSeeds(bot) < SEED_STOCK) supply(bot, ERRAND)?.script else null) ?: supercompost(bot)
            ?: supply(bot, ERRAND)?.script ?: return null
        bot.nextRestock = now + RESTOCK_INTERVAL
        return errand
    }

    private fun supercompost(bot: Bot): BotScript? = MakeCompostBotScript.SITES.keys.shuffled().map {
        MakeCompostBotScript(bot, it, CompostBinType.SUPERCOMPOST, ERRAND, target = CompostBin.MAX_ITEMS,
            returnProfit = !bot.preferences.canChooseActivity(BotActivity.TRAINING_SKILLS), buysPineapples = true)
    }.firstOrNull { it.canPrepare() }

    /**
     * Uses a harvest at once: for the bot's own potions if it can brew them, or else for sale where brewers ask for it.
     */
    fun useHarvest(bot: Bot) {
        val herbs = HerbSeed.entries.map { it.produce.id }.filter { bot.totalItemAmount(it) > 0 }
        if (herbs.isEmpty()) return
        val brewing = if (!BotCombatActionHandler.wantsToTrain(bot, Skill.HERBLORE)) null else
            BotProductionPlanner.select(bot, Skill.HERBLORE, minOf(bot.herblore.level, bot.herblore.staticLevel), true, ERRAND,
                aimStock = AimStock.OWNED)
        if (brewing != null) {
            bot.log("Brewing with the harvest.")
            bot.scriptStack.softPushHead(brewing)
            return
        }
        if (!BotMarketCooldown.ready(bot, BotTradePurpose.SELL)) return
        val herb = herbs.filter { BotTradeManager.saleableAmount(bot, it) >= BotSupplyLots.minimumLot(it) }
            .maxByOrNull { bot.world.economy.getPrice(it) * BotTradeManager.saleableAmount(bot, it) } ?: return
        bot.log("Taking the harvest to the market.")
        // A brewer who asks for herbs somewhere is waiting for somebody to walk up.
        bot.scriptStack.softPushHead(HerbloreStock.market(bot)?.let {
            TradeBotScript(bot, BotTradePurpose.SELL, it, saleTarget = herb)
        } ?: MerchantingCoordinator.saleTrip(bot, herb))
    }
}
