package game.bot.scripts.food

import engine.bot.coordinator.skill.OwnedRestock
import api.bot.action.BotSupplyPurchase
import api.bot.action.food.BotFood
import api.bot.action.trading.BotFoodDemand
import api.bot.action.trading.BotMarketplace
import api.bot.action.trading.BotTradeIntentions
import api.bot.action.trading.BotTradePurpose
import api.bot.script.DynamicBotScript
import api.bot.webwalk.walk.WebWalker
import api.predef.ext.totalItemAmount
import api.predef.itemName
import game.bot.scripts.trading.TradeBotScript
import io.luna.game.model.item.Item
import io.luna.game.model.mob.bot.Bot
import kotlinx.coroutines.future.await
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

/**
 * The [BotFood.Way.FOOD_MARKET] session: buys up to [needed] bites of food that counts from players at a market.
 *
 * The bot first asks for food the way the trade code knows it, with its amount and its counting floor. Then it goes
 * to the nearest market with a free trading spot where somebody sells food that counts, buys from the sellers there,
 * and waits with a buying advert for more. Still short, it walks on to Varrock or Falador park if there is a seller. A
 * [quick] buyer, one that acts on impulse, only looks at the nearest market, and leaves after a minute.
 *
 * Each stop is a marketplace trade for one food, the best value a seller there has. The bid starts from what the bot
 * last paid for it ([BotFood.bid]).
 *
 * @author TheLining
 */
class BuyFoodAtMarketScript(bot: Bot, private val needed: Int, private val quick: Boolean, least: Int = 0,
                            private val maximumCoins: Long = Long.MAX_VALUE) :
    DynamicBotScript(bot) {

    companion object {

        /**
         * How long a bot waits at a market once there.
         */
        private val WAIT = 5.minutes

        /**
         * How long a quick buyer stays at a market once there.
         */
        private val QUICK_WAIT = 1.minutes

        /**
         * The time allowed for a bank stop for coins on the way.
         */
        private val BANK_STOP = 2.minutes

        /**
         * The milliseconds in one unit of the walker's trip cost: a tick while running.
         */
        private const val TICK = 600L

        /**
         * How many of the nearest markets with room have their walk planned.
         */
        private const val NEAREST = 3

        /**
         * The markets a bot walks on to when the first had no food for it: the busiest.
         */
        private val BUSIEST = listOf(BotMarketplace.VARROCK, BotMarketplace.FALADOR_PARK)

        /**
         * How far above the guide price a buyer looks at sellers' food, as a buyer short of food pays.
         */
        private const val PRICE_FACTOR = 10L

        /**
         * @param least The least a food has to heal.
         * @return Whether the bot can try a market: a seller at a market with room has food that heals enough at a price
         * the bot pays. A [quick] buyer only looks at the nearest of them.
         */
        fun mayTry(bot: Bot, quick: Boolean, least: Int = BotFood.leastHeal(bot)): Boolean {
            if (!BotSupplyPurchase(bot, bot.actionHandler).safe()) return false
            val markets = BotMarketplace.trading(bot).filter { it.hasAvailableTradingSpot(bot) }
                .sortedBy { it.arrival.computeLongestDistance(bot.position) }
            val ids = BotFood.countedIds(bot, least)
            val coins = allowance(bot)
            return (if (quick) markets.take(1) else markets).any { market -> sells(bot, market, ids, coins) }
        }

        /**
         * @return Whether somebody at [market] sells one of [ids] at a price that a bot with [coins] to spend pays.
         */
        private fun sells(bot: Bot, market: BotMarketplace, ids: Set<Int>, coins: Long): Boolean =
            TradeBotScript.carriedSupply(bot, ids, listOf(market)).any {
                val guide = bot.world.economy.getPrice(it.id)
                it.unitPrice <= coins && (guide < 1L || it.unitPrice <= guide * PRICE_FACTOR)
            }

        /**
         * @return The coins the bot spends on food: its usual share for buying, of what it carries and banks.
         */
        private fun allowance(bot: Bot): Long = (BotSupplyPurchase(bot, bot.actionHandler).coins() *
            BotTradeIntentions.budgetFraction(bot, BotTradePurpose.BUY)).toLong()

        /**
         * @return The pieces of [id] that make up [bites] bites.
         */
        private fun pieces(id: Int, bites: Int): Int {
            val each = BotFood.bites(id)
            return (bites + each - 1) / each
        }
    }

    /**
     * The least a food has to heal to be bought.
     */
    private val least = if (least > 0) least else BotFood.leastHeal(bot)

    /**
     * The bites of such food the bot had when the session began.
     */
    private val had = BotFood.count(bot, this.least)

    /**
     * The markets visited so far.
     */
    private val visited = ArrayList<BotMarketplace>()

    private val coinsBefore = BotSupplyPurchase(bot, bot.actionHandler).coins()

    /** What is left of the [maximumCoins] that the errand may spend. */
    internal fun coinsLeft(): Long =
        (maximumCoins - (coinsBefore - BotSupplyPurchase(bot, bot.actionHandler).coins()).coerceAtLeast(0L))
            .coerceAtLeast(0L)

    override suspend fun run(): Boolean {
        fun allowed() = !isPaused() && !isTerminated() && bot.scriptStack.current() === this
        val got = BotFood.count(bot, least) - had
        val stops = if (quick) 1 else 2
        if (got >= needed || visited.size >= stops || !allowed() || !BotSupplyPurchase(bot, handler).safe()) {
            return done(got)
        }
        BotTradeIntentions.requestFood(bot, (needed - got).coerceIn(1, 28), least) ?: return done(got)
        if (OwnedRestock.food(bot, needed - got, least)) return true
        val (market, walk) = (if (visited.isEmpty()) nearest() else onward()) ?: return done(got)
        visited += market
        val trade = trade(market, walk, needed - got) ?: return done(got)
        if (!allowed()) return true
        bot.scriptStack.pushHead(trade)
        return false
    }

    /**
     * @return The nearest market with room and a seller by the walker's trip cost, of the [NEAREST] nearest in a
     * straight line that the bot trades at, and that cost.
     */
    private suspend fun nearest(): Pair<BotMarketplace, Double>? =
        cheapest(BotMarketplace.trading(bot).filter(::worthwhile)
            .sortedBy { it.arrival.computeLongestDistance(bot.position) }.take(NEAREST))

    /**
     * @return The nearer of Varrock and Falador park, if not visited and with room and a seller, and its trip cost.
     */
    private suspend fun onward(): Pair<BotMarketplace, Double>? =
        cheapest(BotMarketplace.trading(bot).filter { it in BUSIEST && it !in visited && worthwhile(it) })

    private fun worthwhile(market: BotMarketplace): Boolean = market.hasAvailableTradingSpot(bot) &&
        sells(bot, market, BotFood.countedIds(bot, least), allowance(bot))

    private suspend fun cheapest(markets: List<BotMarketplace>): Pair<BotMarketplace, Double>? =
        markets.map { it to WebWalker.planAsync(bot, it.arrival) }.mapNotNull { (market, plan) ->
            val cost = try {
                plan.await()?.cost
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            cost?.let { market to it }
        }.minByOrNull { it.second }

    /**
     * @return The trade that buys [missing] bites at [market]: the best value a seller there has at a price the bot
     * pays, or `null` if there is none.
     */
    private fun trade(market: BotMarketplace, walk: Double, missing: Int): TradeBotScript? {
        val ids = BotFood.countedIds(bot, least).filterTo(HashSet()) { BotFoodDemand.handles(bot, it) }
        val seller = TradeBotScript.carriedSupply(bot, ids, listOf(market))
            .filter { it.unitPrice <= BotFoodDemand.priceCeiling(bot, it.id, pieces(it.id, missing)) }
            .minByOrNull { it.unitPrice.toDouble() / BotFoodDemand.remainingHealing(it.id) }
        if (seller == null) {
            bot.log("Food: no seller at ${market.name.lowercase()} has food for it.")
            return null
        }
        val id = seller.id
        val ceiling = BotFoodDemand.priceCeiling(bot, id, pieces(id, missing))
        val left = coinsLeft()
        val price = maxOf(BotFood.bid(bot, id), seller.unitPrice).coerceAtMost(minOf(ceiling, left))
        if (price < 1L) return null
        val now = System.currentTimeMillis()
        val stay = (walk * TICK).toLong().milliseconds + BANK_STOP + if (quick) QUICK_WAIT else WAIT
        val amount = minOf(pieces(id, missing).toLong(), left / price).toInt()
        bot.log("Food: buying $amount ${itemName(id)} at ${market.name.lowercase()} for up to $price each.")
        return TradeBotScript(bot, BotTradePurpose.BUY, market, stay,
            purchaseTarget = Item(id, bot.totalItemAmount(id) + amount),
            purchasePrice = price, purchaseDeadline = now + stay.inWholeMilliseconds,
            maximumPurchaseCoins = if (maximumCoins == Long.MAX_VALUE) null
            else left.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
    }

    private fun done(got: Int): Boolean {
        bot.log("Food: got ${got.coerceAtLeast(0)} of $needed bites at markets.")
        return true
    }
}
