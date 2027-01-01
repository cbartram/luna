package engine.bot.coordinator

import api.attr.Attr
import api.attr.getValue
import api.attr.setValue
import api.bot.action.BotCombatActionHandler
import api.bot.action.trading.NativeOutputDemand
import api.bot.action.trading.BotExchangeBook
import api.bot.action.trading.BotExchangeOrders
import api.bot.action.trading.BotExchangeSelling
import api.bot.action.trading.BotMarketPreference
import api.predef.runecrafting
import engine.bot.coordinator.skill.BotProductionPlanner
import game.skill.runecrafting.craftRune.CraftableRune
import api.bot.action.trading.BotMerchantCapital
import api.bot.action.trading.NativeShopOpportunities
import api.bot.isRealBot
import api.bot.script.BotScript
import api.bot.script.BotScript.ActionSafety
import engine.bot.coordinator.skill.FishingScriptFactory
import engine.bot.coordinator.skill.GatheringOpportunity
import engine.bot.coordinator.skill.MiningScriptFactory
import engine.bot.coordinator.skill.NativeProductionOpportunities
import engine.bot.coordinator.skill.SkillingCoordinator.Companion.profitMode
import engine.bot.coordinator.skill.SkillingScriptFactory
import engine.bot.coordinator.skill.WoodcuttingScriptFactory
import engine.controllers.Controllers.inWilderness
import game.bot.scripts.BarrowsBotScript
import game.bot.scripts.trading.NativeShopProfitScript
import io.luna.game.model.EntityState
import io.luna.game.model.World
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.brain.BotActivity
import io.luna.util.RandomUtils
import api.predef.rand
import kotlin.math.ln1p
import kotlin.math.pow
import kotlin.time.Duration.Companion.minutes

/**
 * Chooses a funded production, gathering or shop route when the ordinary brain selects merchanting.
 * Route previews do not commit stock, coins or demand. Existing market and trade visits are the fallback.
 *
 * @author lare96
 */
internal object MerchantWork {
    private const val DECISIONS_PER_TICK = 2

    /** How many bots a tick look for work for buy offers, apart from the decisions of merchants. */
    private const val ORDER_LOOKS_PER_TICK = 1

    /** The longest that work for a buy offer takes. The sale comes on top, as for any errand to the desks. */
    private const val ORDER_WORK_MILLIS = 20 * 60_000L

    /** The part of the outings of a bot that needs coins that go to a buy offer, while it has work for one. */
    private const val ORDER_SHARE = 0.8
    /** How long a rune crafting trip for a buy offer takes, in ticks. */
    private const val RUNE_TRIP_TICKS = 1_000.0

    private var Bot.nextProfitCheck by Attr.long()

    /** When the bot looks for work for buy offers of the exchange again. */
    private var Bot.nextOrderCheck by Attr.long()
    private var lastWorld: World? = null
    private var lastTick = Long.MIN_VALUE
    private var decisions = 0
    private var orderLooks = 0

    fun script(bot: Bot, capital: BotMerchantCapital.Balance? = null,
               now: Long = System.currentTimeMillis()): BotScript? {
        if (capital?.busy == true || !bot.isRealBot() ||
            bot.isTemporary || bot.isConnectedPlayer || !takesPart(bot) ||
            now < bot.nextProfitCheck || bot.state != EntityState.ACTIVE ||
            bot.inWilderness() || !ActionSafety.NON_COMBAT.allows(bot)) return null
        val tick = bot.world.currentTick
        startTick(bot.world)
        val jitter = jitter(bot)
        if (decisions >= DECISIONS_PER_TICK) {
            bot.nextProfitCheck = now + 600L + jitter % 4_201L
            return null
        }
        decisions++
        bot.nextProfitCheck = now + 20_000L + jitter

        val ids = NativeOutputDemand.candidateIds(bot)
        val canSkill = canSkill(bot, capital)
        val production = if (canSkill && capital?.cashRecovery != true) NativeProductionOpportunities.merchantHint(bot) else 0.0
        val shops = if (capital?.cashRecovery == true && capital.stockingCoins < 1L) null
            else NativeShopOpportunities.preview(bot, ids, now, capital)
        val gathering = if (canSkill) gather(bot, ids.toSet()) else null
        val exponent = 0.5 + bot.personality.intelligence.coerceIn(0.0, 1.0)
        val work = linkedMapOf<() -> BotScript?, Double>()
        fun add(score: Double, start: () -> BotScript?) {
            if (score.isFinite() && score > 0.0) work[start] = ln1p(score).pow(exponent)
        }
        add(production) {
            NativeProductionOpportunities.merchantScript(bot, minOf(20.minutes, SkillingScriptFactory.getDuration(bot)))
                ?.also { bot.profitMode = true }
        }
        if (shops != null) add(shops.score) {
            NativeShopOpportunities.admit(bot, shops)?.let { NativeShopProfitScript(bot, it) }
        }
        if (gathering != null) add(gathering.quote.score) {
            gathering.start(ArrayList(), 20.minutes).also { bot.profitMode = true }
        }
        if (work.isEmpty()) return null
        work[{ null }] = if (bot.preferences.isMerchant) 0.8 else 1.2
        return RandomUtils.weightedRoll(work)?.invoke()
    }

    /**
     * Work for a buy offer of the exchange, for the start of an outing of a bot that takes part: something it can make,
     * buy in a shop, gather, pick up from the ground or steal for an offer. What each brings for its time weighs it. A bot takes on one at a time. Without such work, or while the exchange is
     * closed, it draws no random number and changes nothing.
     */
    fun orderScript(bot: Bot, now: Long = System.currentTimeMillis()): BotScript? {
        if (!bot.isRealBot() || bot.isTemporary || bot.isConnectedPlayer || now < bot.nextProfitCheck ||
            now < bot.nextOrderCheck || bot.state != EntityState.ACTIVE || bot.inWilderness() ||
            !ActionSafety.NON_COMBAT.allows(bot)) return null
        val orders = NativeOutputDemand.exchangeBids(bot).keys
        if (orders.isEmpty() || !NativeOutputDemand.takesPart(bot) || BotExchangeOrders.held(bot) > 0 ||
            !BotExchangeOrders.hasSlot(bot)) return null
        // A bot that logs out before the work is done and sold does not look.
        if (BotExchangeSelling.leavingSoon(bot, now + ORDER_WORK_MILLIS)) return null
        startTick(bot.world)
        if (orderLooks >= ORDER_LOOKS_PER_TICK) return null
        orderLooks++
        bot.nextOrderCheck = now + 20_000L + jitter(bot)
        // The capital is only looked at when there may be work, as that draws random numbers.
        val canSkill = canSkill(bot, null)
        val hint = if (canSkill) NativeProductionOpportunities.merchantHint(bot, ordersOnly = true) else 0.0
        val gathering = if (canSkill) gatherForOrder(bot, orders) else null
        // A look at the shops takes a few items, so only those that a shop sells are put up for it.
        val shopItems = orders.filter { bot.world.shops.catalogueSources(it).any() }
        val runes = if (canSkill) CraftableRune.entries.filter { it.id in orders } else emptyList()
        val drops = if (bot.preferences.isSkiller) emptyList()
            else EquipmentDropSources.all().map { it.itemId }.filter { it in orders }
        // A visit to the Barrows for the offers goes only with supplies that the bot has.
        val pieces = if (BarrowsBotScript.strongEnough(bot)) BarrowsOrders.wanted(bot, now)
            .takeIf { it.isNotEmpty() && BarrowsBotScript.eligible(bot) }.orEmpty() else emptyList()
        val keeps = OrderOutings.Keeps(bot)
        val outings = OrderOutings.pickups(bot, orders, keeps) +
            listOfNotNull(if (canSkill) OrderOutings.pickpocket(bot, orders, keeps) else null)
        if (hint <= 0.0 && gathering == null && shopItems.isEmpty() && runes.isEmpty() && drops.isEmpty() &&
            outings.isEmpty() && pieces.isEmpty()) return null
        val capital = BotMerchantCapital.snapshot(bot)
        if (capital.busy) return null
        val work = linkedMapOf<() -> BotScript?, Double>()
        fun add(score: Double, start: () -> BotScript?) {
            if (score.isFinite() && score > 0.0) work[start] = ln1p(score)
        }
        // What needs no coins goes to somebody at once, so much stock or few coins do not hold it back.
        add(hint) {
            NativeProductionOpportunities.merchantScript(bot, minOf(20.minutes, SkillingScriptFactory.getDuration(bot)),
                ordersOnly = true)?.also { bot.profitMode = true }
        }
        val deal = NativeShopOpportunities.preview(bot,
            shopItems.filter { NativeOutputDemand.orders(bot, it) != null }, now, capital, catalogue = false,
            offersOnly = true)
        if (deal != null) {
            add(deal.score) { NativeShopOpportunities.admit(bot, deal)?.let { NativeShopProfitScript(bot, it) } }
        }
        val bids = NativeOutputDemand.exchangeBids(bot)
        fun worth(id: Int): Double = bids[id]?.let { it.price.toDouble() * it.quantity } ?: 0.0
        for (rune in runes) {
            if (NativeOutputDemand.orders(bot, rune.id) == null) continue
            add(worth(rune.id) / RUNE_TRIP_TICKS) {
                BotProductionPlanner.fundedRune(bot, bot.runecrafting.staticLevel, 10.minutes, rune,
                    buys = !capital.cashRecovery && !capital.stockHeavy)?.also { bot.profitMode = true }
            }
        }
        if (drops.any { NativeOutputDemand.orders(bot, it) != null }) {
            EquipmentDropJobs.customerRate(bot, now)?.let { rate ->
                add(rate) { EquipmentDropJobs.customerHunt(bot, now)?.also { bot.profitMode = true } }
            }
        }
        if (pieces.isNotEmpty()) add(BarrowsOrders.rate(bot, pieces)) {
            BarrowsBotScript.visit(bot, pieces).also { bot.profitMode = true }
        }
        if (gathering != null) add(gathering.quote.score) {
            gathering.start(ArrayList(), 20.minutes).also { bot.profitMode = true }
        }
        for (outing in outings) add(outing.rate) { outing.start()?.also { bot.profitMode = true } }
        if (work.isEmpty() || !rand(ORDER_SHARE)) return null
        while (work.isNotEmpty()) {
            val start = RandomUtils.weightedRoll(work) ?: break
            start()?.let {
                bot.nextProfitCheck = now + 20_000L + jitter(bot)
                return it
            }
            work.remove(start)
        }
        return null
    }

    private fun startTick(world: World) {
        val tick = world.currentTick
        if (lastWorld !== world || lastTick != tick) {
            lastWorld = world
            lastTick = tick
            decisions = 0
            orderLooks = 0
        }
    }

    private fun jitter(bot: Bot): Long =
        Math.floorMod(bot.usernameHash xor (bot.world.currentTick * -7046029254386353131L), 30_001L)

    private fun canSkill(bot: Bot, capital: BotMerchantCapital.Balance?): Boolean =
        capital?.stockHeavy != true && bot.preferences.canChooseActivity(BotActivity.PROFIT_SKILLS) &&
            bot.preferences.activities[BotActivity.PROFIT_SKILLS]?.let { it.isFinite() && it > 0.0 } == true

    /**
     * The first gathering skill that has something for a buy offer. Each bot starts with another one, without a random
     * number.
     */
    private fun gatherForOrder(bot: Bot, orders: Set<Int>): GatheringOpportunity? {
        val factories = listOf(FishingScriptFactory, MiningScriptFactory, WoodcuttingScriptFactory)
        val start = Math.floorMod(bot.usernameHash xor bot.world.currentTick, factories.size.toLong()).toInt()
        for (step in factories.indices) {
            val factory = factories[(start + step) % factories.size]
            if (!BotCombatActionHandler.mayGainExperience(bot, factory.skillId)) continue
            val level = bot.skill(factory.skillId).staticLevel
            val found = when (factory) {
                FishingScriptFactory -> FishingScriptFactory.profitCandidate(bot, level, marketOnly = true,
                    items = orders)
                MiningScriptFactory -> MiningScriptFactory.profitCandidate(bot, level, marketOnly = true,
                    items = orders)
                else -> WoodcuttingScriptFactory.profitCandidate(bot, level, marketOnly = true, items = orders)
            }
            if (found != null && found.quote.marketOnly &&
                NativeOutputDemand.orders(bot, found.quote.itemId) != null) return found
        }
        return null
    }

    /**
     * Bots that seek profit, and while the exchange is open to them also those that need coins.
     */
    private fun takesPart(bot: Bot): Boolean = BotMarketPreference.profitSeeking(bot) ||
        BotExchangeBook.open(bot) && BotExchangeOrders.shortOfCoins(bot)

    /**
     * Previews one supported gathering skill per decision. Higher and preferred skills get more chances.
     */
    private fun gather(bot: Bot, items: Set<Int>): GatheringOpportunity? {
        val skills = linkedMapOf<SkillingScriptFactory, Double>()
        for (factory in listOf(FishingScriptFactory, MiningScriptFactory, WoodcuttingScriptFactory)) {
            val skill = factory.skillId
            if (!BotCombatActionHandler.mayGainExperience(bot, skill)) continue
            skills[factory] = 1.0 + bot.skill(skill).staticLevel / 30.0 +
                if (skill in bot.preferences.skills) 1.0 else 0.0
        }
        val factory = RandomUtils.weightedRoll(skills) ?: return null
        val level = bot.skill(factory.skillId).staticLevel
        return when (factory) {
            FishingScriptFactory -> FishingScriptFactory.profitCandidate(bot, level, marketOnly = true, items = items)
            MiningScriptFactory -> MiningScriptFactory.profitCandidate(bot, level, marketOnly = true, items = items)
            WoodcuttingScriptFactory -> WoodcuttingScriptFactory.profitCandidate(bot, level, marketOnly = true, items = items)
            else -> null
        }
    }
}
