package engine.bot.coordinator

import api.bot.action.BotExchangeStock
import api.bot.action.stockIdFor
import api.bot.action.trading.BotTradePurpose
import api.bot.action.trading.BotExchangeBook
import api.bot.action.trading.BotExchangeSelling
import api.bot.action.trading.BotTradeManager
import api.bot.action.trading.BotTradePrice
import api.bot.action.trading.BotTradeIntentions
import api.bot.action.trading.BotTrainingSupplies
import api.bot.isRealBot
import api.bot.action.trading.BotMarketCooldown
import api.bot.action.trading.HerbloreStock
import api.bot.action.trading.MerchantStoreBargains
import api.bot.action.trading.BotArmourStock
import api.bot.action.trading.BotExchangeMerchant
import api.bot.action.trading.BotMerchantCapital
import api.attr.Attr
import io.luna.game.model.mob.bot.brain.BotActivity
import api.bot.script.BotScript
import api.bot.script.BotScript.ActionSafety
import api.predef.*
import api.bot.action.trading.BotMarketplace
import api.bot.action.trading.BotStoreSales
import api.predef.ext.*
import game.bot.scripts.trading.ArmourStockScript
import game.bot.scripts.trading.BuyFromStoreBotScript
import game.bot.scripts.trading.BuyStoreBargainBotScript
import game.bot.scripts.ExchangeVisitBotScript
import game.bot.scripts.trading.SellToStoreBotScript
import game.bot.scripts.trading.TradeBotScript
import game.bot.scripts.skills.FirelighterStock
import engine.controllers.Controllers.inWilderness
import io.luna.Luna
import io.luna.game.model.EntityState
import io.luna.game.model.World
import api.bot.script.BotAim
import api.bot.script.ZonedBotScript
import api.bot.zone.SubZone
import game.bot.scripts.NpcCombatScript
import game.bot.scripts.combat.RockCrabBotScript
import game.bot.scripts.skills.BuryBoneBotScript
import game.bot.scripts.skills.CookFoodBotScript
import game.bot.scripts.skills.FarmingBotScript
import game.bot.scripts.skills.FiremakingBotScript
import game.bot.scripts.skills.FishBotScript
import game.bot.scripts.skills.HerbGatheringScript
import game.bot.scripts.skills.MakePotionBotScript
import game.bot.scripts.skills.MakeUnfPotionBotScript
import game.bot.scripts.skills.MineBotScript
import game.bot.scripts.skills.PickpocketBotScript
import io.luna.game.model.Entity
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.brain.BotBrain.BotCoordinator
import io.luna.game.model.item.shop.Currency
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/**
 * Coordinates merchanting activities for bots.
 *
 * Selects economy-related scripts based on the bot's wanted-item stock, merchanting preferences,
 * personality, and finances. Merchants and bots who enjoy merchanting can take funded production,
 * gathering or shop work. Trading also serves personal supplies, upgrades and surplus.
 *
 * Most of the trips of bots to a market, to sell or to buy, go to the Grand Exchange while it is open to them, see
 * [BotExchangeSelling]. So do the sales of what a bot has just gathered or made, see [saleTrip]. A bot also goes there by
 * itself now and then, between two activities ([exchangeErrand]) or from a bank in the middle of one ([bankStop]).
 * Whoever trades by hand does so around the desks as well, see [BotMarketplace.trading].
 *
 * Trading and shop interactions are performed by the scripts pushed onto the bot's script stack.
 * This coordinator only determines which activity the bot should attempt.
 *
 * @author lare96
 */
object MerchantingCoordinator : BotCoordinator {

    private val nextFundingCheck = Attr.long()
    private val nextSupplyVisit = Attr.long()
    private val nextBankStop = Attr.long()
    private var checkedWorld: World? = null
    private var checkedTick = Long.MIN_VALUE
    private var checkedBots = 0

    /**
     * Gives ordinary bots short visits to an existing local marketplace between their usual activities, or to a brewer
     * who waits in any market for something they can spare.
     */
    @JvmStatic
    fun nearbySupplies(bot: Bot): TradeBotScript? {
        if (!bot.isRealBot() || bot.isTemporary || bot.isEventBot || bot.state != EntityState.ACTIVE ||
            bot.inWilderness() || !ActionSafety.NON_COMBAT.allows(bot)) return null
        val now = System.currentTimeMillis()
        val attributes = bot.attributes()
        if (attributes.has(nextSupplyVisit.attr) && now < attributes[nextSupplyVisit.attr]) return null
        HerbloreStock.delivery(bot, now)?.let {
            attributes[nextSupplyVisit.attr] = now + nextVisitDelay(bot)
            return it
        }
        val exchange = BotExchangeBook.open(bot)
        // While the exchange is open nobody waits for this bot at the other markets.
        val markets = if (exchange) listOf(BotMarketplace.VARROCK) else BotMarketplace.entries
        val market = markets.filter {
            it.contains(bot.position) || it.arrival.computeLongestDistance(bot.position) <= 20
        }.minByOrNull { it.arrival.computeLongestDistance(bot.position) }
        if (market == null) {
            attributes[nextSupplyVisit.attr] = now + 60_000L
            return null
        }
        val world = bot.world
        if (checkedWorld !== world || checkedTick != world.currentTick) {
            checkedWorld = world
            checkedTick = world.currentTick
            checkedBots = 0
        }
        if (checkedBots >= 3) return null
        checkedBots++
        attributes[nextSupplyVisit.attr] = now + nextVisitDelay(bot)
        if (!market.hasAvailableTradingSpot(bot)) return null
        if (BotMarketCooldown.ready(bot, BotTradePurpose.BUY, now)) {
            val missing = BotTrainingSupplies.stock(bot, now).entries
                .filter { (id, stock) -> bot.totalItemAmount(id) < stock.target() && bot.canUseWantedItem(id) }
                .sortedByDescending { (id, stock) -> stock.minimum() - bot.totalItemAmount(id) }
            for ((id, stock) in missing.take(3)) {
                TradeBotScript.buySpecific(bot, id, stock.target(), now + 120_000L, nearby = market)?.let { return it }
            }
        }
        if (!BotMarketCooldown.ready(bot, BotTradePurpose.SELL, now)) return null
        // What it can spare it offers at the desks beside it, on one of its errands.
        if (exchange && Math.random() < Luna.settings().exchange().botShare()) return null
        val purpose = if (bot.preferences.isMerchant) BotTradePurpose.MERCHANT_SELL else BotTradePurpose.SELL
        val strategy = BotTradePrice.computePriceStrategy(bot)
        val surplus = BotTradeManager.computeOfferItems(bot, strategy, purpose, nativeTrade = true,
            routineSale = true, suppliesOnly = true)
        if (surplus.isEmpty()) return null
        return TradeBotScript(bot, purpose, market, duration = 4.minutes, suppliesOnly = true)
    }

    /**
     * Work for a buy offer of the exchange that a bot takes up between two activities, see [MerchantWork.orderScript].
     */
    @JvmStatic
    fun exchangeOrder(bot: Bot): BotScript? {
        return MerchantWork.orderScript(bot)
    }

    /**
     * A visit to the Grand Exchange that a bot makes by itself between two activities, see [BotExchangeSelling.errand].
     */
    @JvmStatic
    fun exchangeErrand(bot: Bot): ExchangeVisitBotScript? {
        if (!BotExchangeStock.usable(bot) || !ActionSafety.NON_COMBAT.allows(bot)) return null
        val visit = BotExchangeSelling.errand(bot, short = GoldAcquisitionCoordinator.needsCoins(bot))
        if (visit.isEmpty()) return null
        BotExchangeSelling.claimStart(bot)
        return script(bot, visit)
    }

    /**
     * The trip of a merchant that buys armour to offer it, between two activities, or `null`, see [BotArmourStock]. A
     * merchant that has to turn its stock into coins first makes none.
     */
    @JvmStatic
    fun armourErrand(bot: Bot): BotScript? {
        if (!BotExchangeMerchant.trades(bot) || !BotExchangeStock.usable(bot) ||
            !ActionSafety.NON_COMBAT.allows(bot) || !BotArmourStock.due(bot) ||
            !BotExchangeSelling.mayStart(bot)) return null
        val capital = BotMerchantCapital.snapshot(bot)
        if (capital.busy || capital.cashRecovery) return null
        return ArmourStockScript.select(bot)?.also { BotExchangeSelling.claimStart(bot) }
    }

    /**
     * What a bot may leave at a bank for a visit to the Grand Exchange, and come back to: work that it does by itself in
     * one place, which takes up where it was after a pause. Work with a deadline of its own is left out, and so are
     * fights with a boss.
     */
    private val LEAVABLE: Set<Class<out ZonedBotScript>> = setOf(PickpocketBotScript::class.java,
        MineBotScript::class.java, FishBotScript::class.java, CookFoodBotScript::class.java,
        FiremakingBotScript::class.java, FarmingBotScript::class.java, MakeUnfPotionBotScript::class.java,
        MakePotionBotScript::class.java, BuryBoneBotScript::class.java, NpcCombatScript::class.java,
        RockCrabBotScript::class.java, HerbGatheringScript::class.java)

    /** How far a bank can be from the Grand Exchange, in tiles, for a bot to go there from it and come back. */
    private const val BANK_RANGE = 600

    /** The least time between two visits that a bot makes from a bank. */
    private const val BANK_STOP_MILLIS = 60 * 60_000L

    /**
     * The visit to the Grand Exchange that a bot makes from [bank] in the middle of an activity, or `null`. It is asked
     * each time a bot is about to open a bank, and the activity goes on after the visit.
     *
     * The rules are those of [exchangeErrand]. On top of them the activity has to be one of [LEAVABLE], doing bank work
     * that it starts over after a pause, with nothing else of the bot waiting for it to end, at a bank within
     * [BANK_RANGE] of the desks, and at most once in [BANK_STOP_MILLIS].
     */
    @JvmStatic
    fun bankStop(bot: Bot, bank: Entity, now: Long = System.currentTimeMillis(),
                 errand: (Bot) -> ExchangeVisitBotScript? = ::exchangeErrand): ExchangeVisitBotScript? {
        // Nothing else is looked at while the exchange is closed.
        if (!BotExchangeStock.usable(bot)) return null
        val attributes = bot.attributes()
        if (attributes.has(nextBankStop.attr) && now < attributes[nextBankStop.attr]) return null
        val stack = bot.scriptStack
        val script = stack.current() as? ZonedBotScript ?: return null
        if (script.javaClass !in LEAVABLE || !script.isRunning() || !script.redoesBankWorkWhenResumed) return null
        if (script is NpcCombatScript && (script.bossTarget != null || script.groupBoss)) return null
        // A plan for production and a gathering goal end at a time of day, whatever the script does until then.
        if (script.savedSupplyPlan() != null || script.profitGathering != null) return null
        // A script below this one that has started waits for this one to end.
        if (stack.scripts.any { it !== script && !it.isIdle() }) return null
        if (bank.position.computeLongestDistance(SubZone.GRAND_EXCHANGE.inside) > BANK_RANGE ||
            BotAim.inStint(bot)) return null
        val visit = errand(bot) ?: return null
        attributes[nextBankStop.attr] = now + BANK_STOP_MILLIS
        return visit
    }

    private fun script(bot: Bot, visit: BotExchangeSelling.Visit) =
        ExchangeVisitBotScript(bot, visit.sales, buys = visit.buys, endings = visit.endings, atOnce = visit.atOnce)

    private fun nextVisitDelay(bot: Bot): Long = 15 * 60_000L + Math.floorMod(bot.usernameHash, 6 * 60_000L)

    /**
     * Creates a selling-only follow-up for a completed activity without changing merchant preferences.
     * Ordinary accounts sell ordinary surplus. Merchants sell their available resale stock while retaining
     * concrete personal supplies and preferred equipment.
     */
    internal fun getSellingScript(bot: Bot): BotScript? {
        if (bot.state != EntityState.ACTIVE || bot.inWilderness() || !ActionSafety.NON_COMBAT.allows(bot)) return null
        exchangeVisit(bot)?.let {
            BotExchangeSelling.claimStart(bot)
            return it
        }
        val purpose = sellingPurpose(bot) ?: return null
        val market = sellingMarket(bot)
        return TradeBotScript(bot, purpose, market)
    }

    /**
     * The trip that sells [itemId], which a bot has just gathered or made: to the Grand Exchange if the bot offers it
     * there now, and otherwise to sell it by hand.
     *
     * @param duration How long the bot tries to sell it by hand, or `null` for as long as it likes to trade.
     * @param least What it has to get for one, so that the work was worth it.
     */
    fun saleTrip(bot: Bot, itemId: Int, duration: Duration? = null, least: Long = 0L,
                 market: () -> BotMarketplace = { BotMarketplace.select(bot) }): BotScript {
        exchangeVisit(bot)?.takeIf { it.sells(itemId, least) }?.let {
            BotExchangeSelling.claimStart(bot)
            return it
        }
        return if (duration == null) TradeBotScript(bot, BotTradePurpose.SELL, market(), saleTarget = itemId)
        else TradeBotScript(bot, BotTradePurpose.SELL, market(), duration, saleTarget = itemId)
    }

    /**
     * The visit to the Grand Exchange on which a bot offers to buy [itemId], among what else it is looking for, or `null` if
     * it can not go now or would not offer for it.
     */
    fun buyingTrip(bot: Bot, itemId: Int): ExchangeVisitBotScript? =
        exchangeVisit(bot, buying = true) { 0.0 }?.takeIf { it.buys(itemId) }?.also { BotExchangeSelling.claimStart(bot) }

    /**
     * A visit to the Grand Exchange that brings coins at once, by selling what somebody there buys right now, or `null`.
     */
    internal fun cashVisit(bot: Bot): ExchangeVisitBotScript? {
        if (!BotExchangeStock.usable(bot)) return null
        val visit = BotExchangeSelling.plan(bot, roll = { 0.0 }, short = GoldAcquisitionCoordinator.needsCoins(bot),
            cash = true)
        if (visit.sales.isEmpty()) return null
        BotExchangeSelling.claimStart(bot)
        return script(bot, visit)
    }

    /**
     * The visit to the Grand Exchange that this trip to a market is, or `null` if it goes to a market or a shop. Whoever
     * starts it claims its start with [BotExchangeSelling.claimStart].
     *
     * A bot that is short of coins needs them at once. So it buys nothing there, and only sells what somebody there buys
     * right now.
     *
     * @param buying If this is a trip to buy. It is then `null` unless the visit offers to buy something.
     * @param roll A number from 0 up to 1 that decides about this trip, see [BotExchangeSelling.plan].
     */
    private fun exchangeVisit(bot: Bot, buying: Boolean = false,
                              roll: () -> Double = Math::random): ExchangeVisitBotScript? {
        if (!BotExchangeStock.usable(bot)) return null
        val short = GoldAcquisitionCoordinator.needsCoins(bot)
        if (short && buying) return null
        val visit = BotExchangeSelling.plan(bot, selling = !buying, short = short, roll = roll)
        return visit.takeIf { if (buying) it.buys.isNotEmpty() else it.isNotEmpty() }?.let { script(bot, it) }
    }

    /**
     * Takes herbs and potions to somebody who is asking for them. Anything else sells wherever the bot likes to go.
     */
    private fun sellingMarket(bot: Bot): BotMarketplace = HerbloreStock.market(bot) ?: BotMarketplace.select(bot)

    /**
     * Resolves a useful selling purpose from actual priced, transferable surplus. Empty and negligible
     * offers skip the visit; a follow-up never accidentally chooses a purchase through the general coordinator.
     */
    internal fun sellingPurpose(bot: Bot): BotTradePurpose? {
        if (!BotMarketCooldown.ready(bot, BotTradePurpose.SELL)) return null
        val strategy = BotTradePrice.computePriceStrategy(bot)
        val purposes = if (bot.preferences.isMerchant) listOf(BotTradePurpose.MERCHANT_SELL)
            else listOf(BotTradePurpose.SELL)
        return purposes.firstOrNull { purpose ->
            BotTradeManager.computeOfferItems(bot, strategy, purpose, nativeTrade = true)
                .sumOf { it.totalPrice().toLong() } >=
                BotTradeManager.MINIMUM_OFFER_VALUE
        }
    }

    override fun accept(bot: Bot) {
        FirelighterStock.request(bot)
        val canMarketSell = BotMarketCooldown.ready(bot, BotTradePurpose.SELL)
        val canMarketBuyNow = BotMarketCooldown.ready(bot, BotTradePurpose.BUY)
        if (bot.preferences.isMerchant) {
            val capital = BotMerchantCapital.snapshot(bot)
            val selling = sellingPurpose(bot)
            if ((selling == null || !capital.cashRecovery && !capital.stockHeavy || capital.stockingCoins > 0L) &&
                !capital.busy) {
                MerchantWork.script(bot, capital)?.let {
                    bot.scriptStack.push(it)
                    return
                }
            }
            if (!canMarketSell && !canMarketBuyNow) {
                if (capital.cashRecovery) fundMerchant(bot)
                return
            }
            val canBuy = canMarketBuyNow && !capital.busy &&
                (capital.electiveCoins >= BotTradeManager.MINIMUM_OFFER_VALUE || capital.hasPersonalDemand() &&
                    capital.coins.toDouble() * BotTradeIntentions.budgetFraction(bot, BotTradePurpose.MERCHANT_BUY) >=
                        BotTradeManager.MINIMUM_OFFER_VALUE)
            val purpose = when {
                selling != null && (capital.cashRecovery || capital.stockHeavy) -> selling
                chooseSelling(selling != null, canBuy) -> selling
                canBuy -> BotTradePurpose.MERCHANT_BUY
                else -> null
            }
            if (purpose != null) {
                // Takes the place of the market when the merchant has something to do at the desks.
                // One that shops for itself goes by hand, since an offer for stock would not get it what it needs.
                if (!capital.cashRecovery &&
                    !(purpose == BotTradePurpose.MERCHANT_BUY && capital.hasPersonalDemand())) {
                    exchangeVisit(bot, buying = purpose == BotTradePurpose.MERCHANT_BUY)?.let {
                        BotExchangeSelling.claimStart(bot)
                        bot.scriptStack.push(it)
                        return
                    }
                }
                val market = if (purpose == selling) sellingMarket(bot) else BotMarketplace.select(bot)
                bot.scriptStack.push(TradeBotScript(bot, purpose, market))
                if (!capital.cashRecovery && !capital.stockHeavy)
                    MerchantStoreBargains.poll(bot)?.let { bot.scriptStack.pushTail(BuyStoreBargainBotScript(bot, it)) }
            } else if (capital.cashRecovery) fundMerchant(bot)
            return
        }
        MerchantWork.script(bot)?.let {
            bot.scriptStack.push(it)
            return
        }
        val selling = sellingPurpose(bot)
        val needs = BotTradeIntentions.purchases(bot)
        val strategy = BotTradePrice.computePriceStrategy(bot)
        val payment = if (!canMarketBuyNow || needs.isEmpty()) emptyList() else
            BotTradeManager.computeBudgetedOfferItems(bot, strategy, BotTradePurpose.BUY)
        val canMarketBuy = payment.sumOf { it.totalPrice().toLong() } >= BotTradeManager.MINIMUM_OFFER_VALUE &&
            BotTradeManager.computeExpected(bot, strategy, BotTradePurpose.BUY, payment).isNotEmpty()
        val shopBudget = (bot.totalItemAmount(995).toDouble() *
            BotTradeIntentions.budgetFraction(bot, BotTradePurpose.BUY)).toInt()
        val shops = if (shopBudget <= 0 || needs.isEmpty()) emptyList() else world.shops.values()
            .filter { it.currency == Currency.COINS && it.npcSellers.isNotEmpty() }
        val canShopBuy = needs.any { wanted ->
            shops.any { shop ->
                val price = shop.computeBuyValue(shop.stockIdFor(wanted.id), 1)
                price.isPresent && price.asInt in 1..shopBudget
            }
        }
        val needsItems = canMarketBuy || canShopBuy
        val desperate = BotStoreSales.isDesperate(bot)
        val store = if (canMarketSell && (bot.personality.isDumb || desperate)) SellToStoreBotScript(bot) else null
        val storeOnly = store?.takeIf { selling == null && it.saleCandidates().isNotEmpty() }
        // Takes the place of the market or the shop when this is a selling visit.
        val exchange = exchangeVisit(bot)
        if (chooseSelling(selling != null || storeOnly != null || exchange != null, needsItems)) {
            if (exchange != null) {
                BotExchangeSelling.claimStart(bot)
                bot.scriptStack.push(exchange)
                return
            }
            val shopSale = storeOnly ?: store?.takeIf {
                bot.personality.isDumb && (desperate || randBoolean()) && it.saleCandidates().isNotEmpty()
            }
            if (shopSale != null) {
                bot.scriptStack.push(shopSale)
            } else if (selling != null) {
                val market = sellingMarket(bot)
                bot.scriptStack.push(TradeBotScript(bot, BotTradePurpose.SELL, market))
            }
        } else if (needsItems) {
            // Visit the market before using a shop for wanted items.
            val purpose = BotTradePurpose.BUY
            if (canMarketBuy) {
                // Takes the place of the market when this trip goes to the desks and offers to buy something.
                exchangeVisit(bot, buying = true)?.let {
                    BotExchangeSelling.claimStart(bot)
                    bot.scriptStack.push(it)
                    return
                }
                val market = BotMarketplace.select(bot)
                bot.scriptStack.push(TradeBotScript(bot, purpose, market))
            } else if (canShopBuy) {
                bot.scriptStack.push(BuyFromStoreBotScript(bot, shopBudget))
            }
        }
    }

    /**
     * Uses existing permitted profit activities after useful liquidation is unavailable, with a bounded retry.
     */
    private fun fundMerchant(bot: Bot) {
        val interest = bot.preferences.activities[BotActivity.GENERAL_PROFIT] ?: return
        if (!interest.isFinite() || interest <= 0.0 ||
            !bot.preferences.canChooseActivity(BotActivity.GENERAL_PROFIT)) return
        val now = System.currentTimeMillis()
        val attributes = bot.attributes()
        if (attributes.has(nextFundingCheck.attr) && now < attributes[nextFundingCheck.attr]) return
        attributes[nextFundingCheck.attr] = now + 300_000L
        GeneralProfitCoordinator.getScript(bot, allowRunecrafting = false)?.let { bot.scriptStack.push(it) }
    }

    /**
     * Gives buying and selling equal chances when both are available.
     */
    internal fun chooseSelling(hasSurplus: Boolean, needsItems: Boolean,
                               sellCoinFlip: () -> Boolean = { randBoolean() }): Boolean =
        hasSurplus && (!needsItems || sellCoinFlip())
}
