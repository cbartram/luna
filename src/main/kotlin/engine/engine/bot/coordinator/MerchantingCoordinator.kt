package engine.bot.coordinator

import api.bot.action.BotExchangeStock
import api.bot.action.stockIdFor
import api.bot.action.trading.BotTradePurpose
import api.bot.action.trading.BotExchangeSelling
import api.bot.action.trading.BotTradeManager
import api.bot.action.trading.BotTradePrice
import api.bot.action.trading.BotTradeIntentions
import api.bot.action.trading.BotTrainingSupplies
import api.bot.isRealBot
import api.bot.action.trading.BotMarketCooldown
import api.bot.action.trading.HerbloreStock
import api.bot.action.trading.MerchantStoreBargains
import api.bot.action.trading.BotMerchantCapital
import api.attr.Attr
import io.luna.game.model.mob.bot.brain.BotActivity
import api.bot.script.BotScript
import api.bot.script.BotScript.ActionSafety
import api.predef.*
import api.bot.action.trading.BotMarketplace
import api.bot.action.trading.BotStoreSales
import api.predef.ext.*
import game.bot.scripts.trading.BuyFromStoreBotScript
import game.bot.scripts.trading.BuyStoreBargainBotScript
import game.bot.scripts.ExchangeVisitBotScript
import game.bot.scripts.trading.SellToStoreBotScript
import game.bot.scripts.trading.TradeBotScript
import game.bot.scripts.skills.FirelighterStock
import engine.controllers.Controllers.inWilderness
import io.luna.game.model.EntityState
import io.luna.game.model.World
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.brain.BotBrain.BotCoordinator
import io.luna.game.model.item.shop.Currency
import kotlin.time.Duration.Companion.minutes

/**
 * Coordinates merchanting activities for bots.
 *
 * Selects economy-related scripts based on the bot's wanted-item stock, merchanting preferences,
 * personality, and finances. Merchants and bots who enjoy merchanting can take funded production,
 * gathering or shop work. Trading also serves personal supplies, upgrades and surplus.
 *
 * A part of the selling visits of ordinary bots goes to the Grand Exchange while it is open to them, see
 * [BotExchangeSelling]. A bot also goes there by itself now and then, see [exchangeErrand].
 *
 * Trading and shop interactions are performed by the scripts pushed onto the bot's script stack.
 * This coordinator only determines which activity the bot should attempt.
 *
 * @author lare96
 */
object MerchantingCoordinator : BotCoordinator {

    private val nextFundingCheck = Attr.long()
    private val nextSupplyVisit = Attr.long()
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
        val market = BotMarketplace.entries.filter {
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
        val purpose = if (bot.preferences.isMerchant) BotTradePurpose.MERCHANT_SELL else BotTradePurpose.SELL
        val strategy = BotTradePrice.computePriceStrategy(bot)
        val surplus = BotTradeManager.computeOfferItems(bot, strategy, purpose, nativeTrade = true,
            routineSale = true, suppliesOnly = true)
        if (surplus.isEmpty()) return null
        return TradeBotScript(bot, purpose, market, duration = 4.minutes, suppliesOnly = true)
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

    private fun script(bot: Bot, visit: BotExchangeSelling.Visit) =
        ExchangeVisitBotScript(bot, visit.sales, buys = visit.buys, endings = visit.endings)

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
     * The visit to the Grand Exchange that this selling visit is, or `null` if it goes to a market or a shop. Whoever
     * starts it claims its start with [BotExchangeSelling.claimStart].
     */
    private fun exchangeVisit(bot: Bot): ExchangeVisitBotScript? {
        if (!mayUseExchange(bot)) return null
        return BotExchangeSelling.plan(bot).takeIf { it.isNotEmpty() }?.let { script(bot, it) }
    }

    /** A bot that is short of coins sells for coins that it gets at once, and an offer brings none. */
    private fun mayUseExchange(bot: Bot): Boolean =
        BotExchangeStock.usable(bot) && !GoldAcquisitionCoordinator.needsCoins(bot)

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
