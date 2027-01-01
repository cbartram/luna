package game.bot.scripts.trading

import api.bot.Suspendable.waitFor
import api.bot.action.trading.BotExchangeBook
import api.bot.action.trading.BotExchangeOrders
import api.bot.action.trading.BotExchangeSelling.Lot
import api.bot.action.trading.BotMarketplace
import api.bot.action.trading.BotTradeManager
import api.bot.action.trading.BotTradePurpose
import api.bot.action.trading.GatheringLiquidity
import api.bot.action.trading.NativeOutputDemand
import api.bot.script.BotScript
import api.bot.script.BotScriptData
import api.bot.script.ProductionEconomics
import api.bot.script.ProductionPlan
import api.bot.script.ProductionSaleGuard
import api.predef.SKILL_RUNECRAFTING
import com.google.gson.JsonObject
import engine.exchange.OfferState
import engine.exchange.OfferType
import engine.bot.economy.BotProductionMetrics
import game.bot.scripts.skills.CraftRuneBotScript.Companion.PURE_ESSENCE
import io.luna.game.model.mob.bot.Bot
import io.luna.game.persistence.PlayerData
import game.bot.scripts.ExchangeVisitBotScript
import java.util.UUID
import kotlin.time.Duration.Companion.milliseconds

/**
 * Carries a measured sale batch through one finite native trading visit.
 *
 * @author lare96
 */
class NativeProductionSaleScript(bot: Bot, private val data: SaleData) : BotScript(bot) {

    /**
     * Persists the remaining cargo and the original quote floor when the account logs out.
     *
     * @author lare96
     */
    class SaleData : BotScriptData() {
        lateinit var guard: ProductionSaleGuard
        var remaining = 0
        var retained = 0
        var attempts = 0
        var deadline = 0L
        var quotedPrice = 0L
        var advertiseStock = false
        var minedFireEssence = false
        var waitForBuyer = false

        /** The buy offers of the exchange that the goods are for, if any. */
        internal var order: NativeOutputDemand.Order? = null

        /** If the goods were bought to be sold on. */
        var bought = false

        /** Sales that the bot placed from this time on count as offers of these goods. */
        var soldSince = 0L

        override fun save(data: JsonObject) {
            data.add("guard", guard.save())
            data.addProperty("remaining", remaining)
            data.addProperty("retained", retained)
            data.addProperty("attempts", attempts)
            data.addProperty("deadline", deadline)
            data.addProperty("advertise_stock", advertiseStock)
            if (minedFireEssence) data.addProperty("mined_fire_essence", true)
            if (waitForBuyer) data.addProperty("wait_for_buyer", true)
            order?.let {
                data.addProperty("order_amount", it.amount)
                data.addProperty("order_price", it.price)
                data.addProperty("sold_since", soldSince)
            }
            if (bought) data.addProperty("bought", true)
        }

        override fun load(data: JsonObject) {
            guard = ProductionSaleGuard.load(data.getAsJsonObject("guard"))
            remaining = data.get("remaining").asInt
            retained = data.get("retained").asInt
            attempts = data.get("attempts").asInt
            deadline = data.get("deadline").asLong
            advertiseStock = data.get("advertise_stock")?.asBoolean ?: false
            minedFireEssence = data.get("mined_fire_essence")?.asBoolean ?: false
            waitForBuyer = data.get("wait_for_buyer")?.asBoolean ?: false
            order = data.get("order_amount")?.let {
                NativeOutputDemand.Order(guard.itemId, it.asInt, data.get("order_price").asInt)
            }
            soldSince = data.get("sold_since")?.asLong ?: 0L
            bought = data.get("bought")?.asBoolean ?: false
            require(remaining >= 0 && retained >= 0 && attempts in 0..2 && deadline > 0L)
            require(!minedFireEssence || guard.itemId == PURE_ESSENCE && !advertiseStock)
        }

        /**
         * Removes only a quantity sold through the final validated trade screen.
         */
        fun settle(bot: Bot, quantity: Int, coins: Long) {
            val cost = guard.costFor(quantity, remaining)
            remaining -= quantity
            guard = guard.copy(batchCost = guard.batchCost - cost)
            if (remaining > 0) NativeOutputDemand.track(bot, guard.identity,
                mapOf(guard.itemId to remaining.toLong()), deadline)
            else NativeOutputDemand.release(guard.identity)
            BotProductionMetrics.recordMerchantSale(quantity, coins, cost,
                (System.currentTimeMillis() - guard.startedAt).coerceAtLeast(0))
        }

        /**
         * Journals the same cargo and basis that the live settlement will remove after the trade commits.
         */
        internal fun projectNativeSale(data: PlayerData, quantity: Int) {
            if (!waitForBuyer) return
            val saved = data.scripts.asSequence().mapNotNull { it.data.takeIf { payload -> payload.isJsonObject }?.asJsonObject }
                .single { it.getAsJsonObject("guard")?.get("identity")?.asString == guard.identity }
            saved.addProperty("remaining", remaining - quantity)
            saved.add("guard", guard.copy(batchCost = guard.batchCost - guard.costFor(quantity, remaining)).save())
        }
    }

    companion object {
        /**
         * Carries measured final output, using the materials consumed by a partial Runecrafting trip.
         */
        internal fun create(bot: Bot, plan: ProductionPlan, deadline: Long): BotScript? {
            if (plan.hasNextStage()) return null
            val guard = plan.saleGuard ?: return null
            if (plan.recipe.key == "textile:BOWSTRING" && !plan.allowAcquisition) {
                val amount = minOf(plan.guardedOutputProduced, GatheringLiquidity.listingRoom(bot, guard.itemId, fresh = true))
                val cost = guard.costFor(amount, plan.operations)
                return create(bot, guard.copy(batchCost = cost), amount, deadline, advertiseStock = true)
            }
            val prepared = if (ProductionEconomics.isTiaraBinding(plan.recipe)) {
                guard.copy(batchCost = guard.costFor(plan.completedOperations, plan.currentStageOperations))
            } else if (plan.recipe.skill == SKILL_RUNECRAFTING) {
                val essencePrice = plan.maximumUnitPrices.getValue(plan.recipe.materials.keys.single())
                val cost = guard.costForOperations(plan.completedOperations, plan.currentStageOperations, essencePrice)
                guard.copy(batchCost = cost)
            } else guard
            return create(bot, prepared, plan.guardedOutputProduced, deadline, waitForBuyer = plan.fundedRune)
        }

        /**
         * Carries new goods only, leaving prior and personally retained stock in the account.
         */
        internal fun createForOutput(bot: Bot, planId: String, itemId: Int, amount: Int, minimumUnitPrice: Long,
                                     deadline: Long, advertiseStock: Boolean = false,
                                     minedFireEssence: Boolean = false,
                                     bought: Boolean = false): BotScript? {
            if (minimumUnitPrice !in 1..Int.MAX_VALUE.toLong()) return null
            return create(bot, ProductionSaleGuard(itemId, minimumUnitPrice, 0L, System.currentTimeMillis(), planId),
                amount, deadline, advertiseStock, minedFireEssence, waitForBuyer = minedFireEssence, bought = bought)
        }

        /**
         * Carries a capped shop batch to a live buyer or advertises it at a native marketplace.
         */
        internal fun createShopListing(bot: Bot, id: Int, amount: Int, price: Long, deadline: Long): BotScript? =
            create(bot, ProductionSaleGuard(id, price, 0L, System.currentTimeMillis(), UUID.randomUUID().toString()),
                amount, deadline, advertiseStock = true)

        /**
         * Transfers a production commitment to its sale visit after measuring the final output.
         */
        internal fun create(bot: Bot, guard: ProductionSaleGuard, produced: Int, deadline: Long,
                            advertiseStock: Boolean = false, minedFireEssence: Boolean = false,
                            waitForBuyer: Boolean = false,
                            bought: Boolean = false): BotScript? {
            if (produced < 1) return null
            val minimum = maxOf(guard.minimumPrice,
                ProductionSaleGuard.minimumGross(guard.batchCost, produced.toLong(), taxed = false))
            if (minimum > Int.MAX_VALUE) return null
            val owned = BotTradeManager.transferableAmount(bot, guard.itemId)
            // What was bought for a buy offer is free to sell, also an item that the bot keeps otherwise.
            val forOrder = bought && BotExchangeBook.open(bot) && BotExchangeOrders.work(bot, guard.itemId) != null
            val saleable = if (forOrder) owned
            else if (minedFireEssence)
                BotTradeManager.saleableMinedFireEssence(bot, guard.itemId, (owned - produced).coerceAtLeast(0))
            else BotTradeManager.saleableAmount(bot, guard.itemId)
            val amount = minOf(produced, owned, saleable)
            if (amount < 1 || advertiseStock && (!BotTradeManager.hasNativeSaleStock(bot, guard.itemId, amount) ||
                    minimum * amount < BotTradeManager.MINIMUM_OFFER_VALUE) || !NativeOutputDemand.track(bot, guard.identity,
                    mapOf(guard.itemId to amount.toLong()), deadline,
                    least = mapOf(guard.itemId to minimum))) return null
            return NativeProductionSaleScript(bot, SaleData().also {
                it.guard = guard.copy(minimumPrice = minimum, batchCost = guard.costFor(amount, produced))
                it.remaining = amount
                it.retained = owned - amount
                it.deadline = deadline
                it.advertiseStock = advertiseStock
                it.minedFireEssence = minedFireEssence
                it.waitForBuyer = waitForBuyer
                // Who sells goods that an offer at the desks pays at least as much for takes them there.
                if (BotExchangeBook.open(bot)) it.order = BotExchangeOrders.work(bot, guard.itemId)
                it.bought = bought
                it.soldSince = System.currentTimeMillis()
            })
        }
    }

    /** The visit to the desks of this run, which is not saved, so that a resumed script looks again. */
    private var desk: BotExchangeOrders.Sale? = null

    /** Goes to the desks first when the goods are for buy offers, and tells what became of those. */
    private fun visitDesks(): Boolean {
        val order = data.order ?: return false
        val visited = desk
        if (visited != null) {
            if (!visited.done) giveUp(order, when {
                !visited.looked -> BotExchangeOrders.NOT_REACHED
                !BotExchangeOrders.canSell(bot, order.itemId) -> BotExchangeOrders.NO_SLOT
                BotExchangeBook.wanted(bot, order.itemId, 1L, 1) == null -> BotExchangeOrders.GONE
                else -> BotExchangeOrders.PAYS_LESS
            })
            return false
        }
        if (!BotExchangeBook.open(bot)) {
            giveUp(order, BotExchangeOrders.NOT_REACHED)
            return false
        }
        val itemId = order.itemId
        val least = maxOf(data.guard.minimumPrice, NativeOutputDemand.floor(bot, itemId))
        val buyers = BotExchangeBook.wanted(bot, itemId, least, data.remaining)
        val spare = BotExchangeOrders.spare(bot, itemId, data.remaining, data.retained, data.bought)
        val reason = when {
            buyers == null && BotExchangeBook.wanted(bot, itemId, 1L, 1) == null -> BotExchangeOrders.GONE
            buyers == null -> BotExchangeOrders.PAYS_LESS
            spare < 1 -> BotExchangeOrders.NOT_DONE
            !BotExchangeOrders.canSell(bot, itemId) -> BotExchangeOrders.NO_SLOT
            else -> null
        }
        if (reason != null || buyers == null) {
            giveUp(order, reason ?: BotExchangeOrders.GONE)
            return false
        }
        val sale = BotExchangeOrders.Sale(itemId, data.remaining, data.retained, least, data.bought) {
                quantity, price, sold ->
            data.order = null
            data.settle(bot, quantity, price.toLong() * quantity)
            BotExchangeOrders.sold(bot, itemId, quantity, sold)
        }
        desk = sale
        val lot = Lot(itemId, minOf(buyers.quantity, Int.MAX_VALUE / buyers.worst), buyers.worst,
            bot.world.economy.peekPrice(itemId), spare)
        bot.scriptStack.pushHead(ExchangeVisitBotScript(bot, listOf(lot), atOnce = true, order = sale))
        return true
    }

    /**
     * Counts a sale that the bot placed and that was not told to this script, which happens to a visit that is cut off.
     */
    private fun settleOffers() {
        val order = data.order ?: return
        val exchange = bot.world.exchange ?: return
        val placed = (exchange.offersOf(bot.username) + exchange.unsavedHistory(bot.username).map { it.offer })
            .filter { it.type == OfferType.SELL && it.itemId == order.itemId && it.placedAt >= data.soldSince }
            .distinctBy { it.id }
        // An offer that was ended gave back what it had not sold.
        val offered = placed.sumOf { if (it.state == OfferState.ABORTED) it.filled else it.quantity }
        if (offered < 1) return
        val quantity = minOf(offered, data.remaining)
        data.order = null
        desk?.done = true
        data.settle(bot, quantity, placed.first().price.toLong() * quantity)
        BotExchangeOrders.sold(bot, order.itemId, quantity, placed.sumOf { it.filled })
    }

    private fun giveUp(order: NativeOutputDemand.Order, reason: String) {
        data.order = null
        if (data.bought) BotExchangeOrders.noteUnsold(bot, order.itemId)
        BotExchangeOrders.gaveUp(bot, order.itemId, reason)
    }

    override suspend fun run(): Boolean {
        settleOffers()
        val time = data.deadline - System.currentTimeMillis()
        val guard = data.guard
        if (time < 1 || data.remaining < 1 || data.attempts >= 2 || !awaitActionSafety()) return true
        if (visitDesks()) return false
        fun findBuyer() = NativeOutputDemand.traders(bot).mapNotNull { trader ->
            val quote = if (data.minedFireEssence) trader.fundedEssencePurchase()
                else trader.profitGatheringPurchase(guard.itemId)
            quote?.takeIf { it.price >= guard.minimumPrice &&
                it.price * minOf(data.remaining, it.item.amount) >= BotTradeManager.MINIMUM_OFFER_VALUE }
                ?.let { trader to it }
        }.maxByOrNull { it.second.item.amount }
        var buyer = findBuyer()
        if (buyer == null && data.waitForBuyer) {
            waitFor(time.milliseconds) {
                buyer = findBuyer()
                buyer != null || !isActionSafe()
            }
            if (!isActionSafe()) return true
        }
        if (buyer == null && (!data.advertiseStock || data.attempts > 0)) return true
        val remainingTime = data.deadline - System.currentTimeMillis()
        if (remainingTime < 1L) return true
        val market = buyer?.first?.profitMarketplace() ?: BotMarketplace.select(bot)
        if (!NativeOutputDemand.track(bot, guard.identity,
                mapOf(guard.itemId to data.remaining.toLong()), data.deadline)) return true
        data.attempts++
        data.quotedPrice = buyer?.second?.price ?: guard.minimumPrice
        bot.scriptStack.pushHead(TradeBotScript(bot, BotTradePurpose.SELL, market,
            remainingTime.milliseconds, purchaseDeadline = data.deadline, saleTarget = guard.itemId, fundedSale = data))
        return false
    }

    override suspend fun finish() {
        if (!isPaused()) {
            settleOffers()
            data.order?.let { giveUp(it, BotExchangeOrders.NOT_REACHED) }
            NativeOutputDemand.release(data.guard.identity)
        }
    }

    override fun snapshot(): SaleData = data
}
