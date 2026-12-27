package game.bot.scripts

import api.bot.Suspendable.delay
import api.bot.Suspendable.waitFor
import api.bot.action.BotCombatActionHandler
import api.bot.action.BotSupplySources
import api.bot.bank.BankFetch
import api.bot.isRealBot
import api.bot.zone.SubZone
import api.bot.script.BotScript
import api.bot.script.BotScriptData
import api.bot.script.ProductionPlan
import api.bot.action.trading.BotTradeIntentions
import api.bot.action.trading.BotTrainingSupplies
import api.bot.webwalk.plan.BankAccess
import api.attr.Attr
import api.attr.getValue
import api.attr.setValue
import api.predef.*
import api.predef.ext.contains
import com.google.gson.JsonObject
import engine.bot.economy.BotProductionMetrics
import engine.bot.economy.BotProductionMetrics.FurnaceStage
import engine.bot.coordinator.GoldAcquisitionCoordinator
import engine.bot.coordinator.skill.ThievingScriptFactory
import engine.bot.coordinator.skill.SkillingScriptFactory
import engine.bot.coordinator.skill.SmithingScriptFactory
import engine.controllers.Controllers.inWilderness
import game.content.blastFurnace.BlastFurnace
import game.content.blastFurnace.BlastFurnaceInterface
import game.skill.smithing.BarType
import game.bot.scripts.trading.TradeBotScript
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.item.GroundItem
import io.luna.game.model.item.Item
import io.luna.game.model.item.shop.Shop
import io.luna.game.model.item.Equipment
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.dialogue.MakeItemDialogue
import io.luna.game.model.mob.dialogue.OptionDialogue
import io.luna.game.model.mob.overlay.NumberInput
import io.luna.game.model.`object`.GameObject
import kotlinx.coroutines.withTimeoutOrNull
import java.util.ArrayDeque
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.milliseconds

/**
 * Repeats furnace loads using owned ore, coal, coins and tools through normal player interactions.
 * The dwarves run the furnace while the bot's coffer holds coins, which the bot fills from its own money and takes
 * back when the visit ends. It banks at the chest in the furnace room, cools its bars with a bucket of water and
 * picks up a missing bucket from the room's own spawns.
 * Loaded ore and earned bars belong to native saved stock, so a restored visit recovers them before adding supplies.
 * The foreman charges smelters below 60 Smithing for belt and dispenser access. A saved deadline limits the visit.
 *
 * @author lare96
 */
class BlastFurnaceBotScript(bot: Bot, val selectedBar: BarType = BarType.STEEL,
                            private var prepared: Boolean = false,
                            private var deadline: Long = System.currentTimeMillis() + 1_200_000,
                            private var failures: Int = 0,
                            private var supplyPlan: ProductionPlan? = null,
                            private var shopPurchaseDeadline: Long = 0L,
                            private var remainingOre: Int = -1,
                            private var lastProgress: Long = 0L,
                            private var feeBalance: Long = -1L,
                            private var acquireOre: Boolean = false,
                            private var fundingStage: Int = 0,
                            private var fundingStartedAt: Long = 0L) : BotScript(bot) {
    companion object {
        private const val TRAVEL_MILLIS = 20 * 60_000L
        private const val PURCHASE_MILLIS = 120_000L
        private const val PREPARATION_MILLIS = 30 * 60_000L

        /**
         * Coins a bot puts into its coffer at most, which lasts ten minutes, and the balance it tops up at.
         */
        private const val COFFER_TOPUP = 12_000L
        private const val COFFER_LOW = 1_200L

        /**
         * Ticks one inventory of ore takes, from the bank chest to the bars and back. Measured in a test world.
         */
        private const val LOAD_TICKS = 55

        /**
         * Longest a bot waits in the furnace room without any change to its ore or bars.
         */
        private const val STALL_MILLIS = 5 * 60_000L
        private const val MAXIMUM_VISIT_BARS = 10_000
        private const val FUNDING_MILLIS = 30 * 60_000L
        private var Bot.nextAttempt by Attr.long()

        private fun defer(bot: Bot) { bot.nextAttempt = System.currentTimeMillis() + 15 * 60_000L }

        private fun owned(bot: Bot, id: Int): Long {
            val note = itemDef(id).notedId.orElse(-1)
            return bot.inventory.computeAmountForId(id).toLong() + bot.bank.computeAmountForId(id) +
                if (note >= 0) bot.inventory.computeAmountForId(note).toLong() else 0L
        }

        private fun canWork(bot: Bot): Boolean = BotCombatActionHandler.mayGainExperience(bot, SKILL_SMITHING)

        private fun available(bot: Bot): Boolean = bot.state == EntityState.ACTIVE &&
            ActionSafety.NON_COMBAT.allows(bot) && !bot.inWilderness() &&
            System.currentTimeMillis() >= bot.nextAttempt

        /**
         * The cooling bucket, if this bot owns one. An unowned bucket is left to the room's bucket spawn.
         */
        private fun tools(bot: Bot): List<Item> {
            val bucket = if (owned(bot, BlastFurnace.WATER) > 0) BlastFurnace.WATER else BlastFurnace.BUCKET
            return listOf(Item(bucket)).filter { owned(bot, it.id) > 0L }
        }

        /**
         * Counts the fees still owed for [millis] more furnace use below 60 Smithing, after access already paid for.
         */
        private fun fees(bot: Bot, millis: Long): Int {
            if (bot.smithing.staticLevel >= 60 || millis <= 0L) return 0
            val unpaid = millis - BlastFurnace.accessRemainingMillis(bot, System.currentTimeMillis())
            return if (unpaid <= 0L) 0 else ((unpaid + BlastFurnace.ACCESS_MILLIS - 1) / BlastFurnace.ACCESS_MILLIS).toInt()
        }

        /**
         * Coins the coffer still needs for [millis] in the furnace room. Bots of a bot event pay nothing.
         */
        private fun cofferNeed(bot: Bot, millis: Long): Long {
            if (bot.isEventBot || millis <= 0L) return 0L
            val cost = minOf(millis / 600L * BlastFurnace.COFFER_PER_TICK, COFFER_TOPUP)
            return (cost - BlastFurnace.coffer(bot)).coerceAtLeast(0L)
        }

        /**
         * Holds a Smithing proposal until the production planner has compared its alternatives.
         *
         * @author lare96
         */
        internal data class Visit(val bar: BarType, val ore: Int, val ticks: Double, val fee: Long,
                                  val bars: Int, val recover: Boolean, val acquire: Boolean, val ownedBars: Long,
                                  val access: Long)

        /**
         * Plans repeated bank loads for the session timer. Recovery always takes precedence.
         * Iron and steel are the usual bulk recipes; other bars remain valid for specific goals.
         */
        internal fun quoteVisit(bot: Bot, level: Int, durationMillis: Long, training: Boolean,
                                allowAcquisition: Boolean = true, outputDeficits: Map<Int, Int>? = null,
                                preferredBar: BarType? = null): Visit? {
            if (durationMillis <= 0 || !available(bot) || !canWork(bot)) return null
            val recover = pendingWork(bot)
            val now = System.currentTimeMillis()
            val travelTicks = if (BlastFurnace.present(bot)) 20.0 else 180.0
            val coins = owned(bot, 995)
            val candidates = BarType.entries.asSequence()
                .filter { it.level <= minOf(level, bot.smithing.staticLevel, bot.smithing.level) }
                .filter { recover || (preferredBar == null || preferredBar == it) &&
                    (outputDeficits == null || (outputDeficits[it.id] ?: 0) > 0) }
                .mapNotNull { bar ->
                    val recipe = BlastFurnace.ingredients(bar)
                    val perBar = recipe.sumOf { it.amount }
                    val ownedBars = recipe.minOf { owned(bot, it.id) / it.amount }
                    val stored = BlastFurnace.barCount(bot, bar) + recipe.minOf {
                        BlastFurnace.oreCount(bot, it.id) / it.amount
                    }
                    val load = ((bot.inventory.capacity() - 4) / perBar).coerceAtLeast(1)
                    val capacity = ((durationMillis / 600.0 - travelTicks) * load / LOAD_TICKS).toInt()
                        .coerceIn(0, MAXIMUM_VISIT_BARS)
                    val limit = minOf(capacity, outputDeficits?.get(bar.id) ?: MAXIMUM_VISIT_BARS)
                    // The foreman's fees for the visit and the dwarves' pay for the loads it makes.
                    val access = if (bot.smithing.staticLevel >= 60) 0L else
                        fees(bot, maxOf(FUNDING_MILLIS, durationMillis)).toLong() * BlastFurnace.FEE
                    fun charges(bars: Int): Long {
                        val pay = if (recover && !oreWork(bot)) 0L
                            else (bars + load - 1L) / load * LOAD_TICKS * BlastFurnace.COFFER_PER_TICK
                        return access + (pay - BlastFurnace.coffer(bot)).coerceAtLeast(0L)
                    }
                    var fee = charges(limit)
                    val acquire = !recover && allowAcquisition && ownedBars < limit &&
                        coins > fee && BlastFurnaceSupplies.canAcquire(bot, bar, tools(bot),
                            now + durationMillis, fee, limit)
                    val bars = if (recover) stored else if (acquire) limit else minOf(ownedBars, limit.toLong()).toInt()
                    if (bars < 1) return@mapNotNull null
                    fee = charges(bars)
                    val ticks = travelTicks + ((bars + load - 1) / load) * LOAD_TICKS.toDouble()
                    Visit(bar, if (recover) 0 else bars * perBar, ticks, fee, bars, recover, acquire, ownedBars, access)
                }.filter { it.recover || training || outputDeficits != null || visitScore(bot, it, false) > 0 }
                .toList()
            if (recover) return candidates.maxByOrNull { it.bars }
            val stocked = candidates.filter { it.ownedBars >= minOf(it.bars, 24).toLong() }
            val available = stocked.ifEmpty { candidates }
            val bulk = available.filter { it.bar == BarType.IRON || it.bar == BarType.STEEL }
            return (if (preferredBar == null && outputDeficits == null) bulk.ifEmpty { available } else available)
                .maxByOrNull { visitScore(bot, it, training || outputDeficits != null) }
        }

        /**
         * Gives a stocked smelting session priority when bars still need replenishing.
         */
        internal fun preferredVisit(bot: Bot, visit: Visit): Boolean =
            visit.recover || (visit.ownedBars >= minOf(visit.bars, 24).toLong() &&
                (owned(bot, visit.bar.id) < 100 || visit.ownedBars >= 2 * owned(bot, visit.bar.id))) ||
                visit.acquire && owned(bot, visit.bar.id) < 24

        internal fun visitScore(bot: Bot, visit: Visit, training: Boolean): Double {
            if (visit.recover) return Double.MAX_VALUE
            val bar = visit.bar
            val xp = bar.smeltXp * visit.bars * if (bar == BarType.GOLD &&
                bot.equipment.computeIdForIndex(Equipment.HANDS) == 776) 2.5 else 1.0
            val economy = bot.world.economy
            val input = BlastFurnace.ingredients(bar).sumOf { it.amount * economy.getPrice(it.id).toDouble() }
            val net = (economy.getPrice(bar.id) - input) * visit.bars - visit.fee
            return if (training) xp / visit.ticks / (1.0 + (-net).coerceAtLeast(0.0) / xp)
                else net / visit.ticks
        }

        internal fun startVisit(bot: Bot, visit: Visit, durationMillis: Long): BlastFurnaceBotScript =
            BlastFurnaceBotScript(bot, visit.bar, deadline = System.currentTimeMillis() + durationMillis,
                remainingOre = visit.ore, feeBalance = visit.access, acquireOre = visit.acquire)

        internal fun pendingWork(bot: Bot): Boolean = BlastFurnace.totalBars(bot) > 0 || oreWork(bot)

        /**
         * Reports ore still moving on the belt or enough loaded ore for another bar.
         */
        private fun oreWork(bot: Bot): Boolean = BlastFurnace.beltCount(bot) > 0 ||
            BarType.entries.any { bar -> bar.level <= bot.smithing.level &&
                BlastFurnace.ingredients(bar).all { BlastFurnace.oreCount(bot, it.id) >= it.amount } }

        /**
         * Reserves owned tools, the foreman's fees for [visitMillis] of furnace use and the coins the coffer needs, then
         * fills the remaining inventory with a complete recipe. Existing furnace stock contributes to the recipe; depositing ore frees room for its bars.
         * Without a complete owned recipe, coins for the loads one inventory of bars allows, plus one spare, are
         * carried for the room's ore seller instead.
         */
        fun supplies(bot: Bot, bar: BarType, includeOre: Boolean = true,
                     visitMillis: Long = BlastFurnace.ACCESS_MILLIS, maximumBars: Int = Int.MAX_VALUE): List<Item>? {
            if (bot.smithing.staticLevel < bar.level) return null
            val supplies = tools(bot).toMutableList()
            val coins = owned(bot, 995)
            val access = if (BlastFurnace.hasAccess(bot)) 0L else BlastFurnace.FEE.toLong()
            if (coins < access) return null
            if (includeOre && !bot.isEventBot && coins - access + BlastFurnace.coffer(bot) < COFFER_LOW) return null
            var carried = minOf(fees(bot, visitMillis).toLong(), coins / BlastFurnace.FEE) * BlastFurnace.FEE
            carried += minOf(cofferNeed(bot, visitMillis), coins - carried)
            val ore = mutableListOf<Item>()
            if (includeOre) {
                val recipe = BlastFurnace.ingredients(bar)
                val feeSlot = if (carried > 0L) 1 else 0
                // Leave room for the bucket, spade and hammer that can be picked up during the visit.
                val slots = bot.inventory.capacity() -
                    (if (maximumBars != Int.MAX_VALUE) maxOf(3, supplies.size) else supplies.size) - feeSlot
                val maximum = minOf(maximumBars, recipe.minOf {
                    minOf(255L / it.amount, (owned(bot, it.id) + BlastFurnace.oreCount(bot, it.id)) / it.amount).toInt()
                })
                val batches = (maximum downTo 1).firstOrNull { count ->
                    recipe.sumOf { (it.amount * count - BlastFurnace.oreCount(bot, it.id)).coerceAtLeast(0) } <= slots
                }
                if (batches != null) ore += recipe.mapNotNull {
                    val amount = (it.amount * batches - BlastFurnace.oreCount(bot, it.id)).coerceAtLeast(0)
                    if (amount > 0) Item(it.id, amount) else null
                } else {
                    if (maximumBars != Int.MAX_VALUE) return null
                    val shop = BlastFurnaceSupplies.seller(bot, bar) ?: return null
                    val barSlots = bot.inventory.capacity() - supplies.size - 1
                    val load = BlastFurnaceSupplies.sellerLoad(bot, bar, shop, barSlots, coins - carried) ?: return null
                    carried += minOf(coins - carried, load.coins * ((barSlots / load.bars).coerceAtLeast(1) + 1))
                }
            }
            if (carried > 0L) supplies += Item(995, carried.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
            return supplies + ore
        }

        fun eligible(bot: Bot): Boolean = eligible(bot, BarType.STEEL)
        fun eligible(bot: Bot, bar: BarType): Boolean = available(bot) && canWork(bot) &&
            bar.level <= bot.smithing.level && bar.level <= bot.smithing.staticLevel &&
            (supplies(bot, bar, !pendingWork(bot)) != null ||
                BlastFurnaceSupplies.create(bot, bar, tools(bot),
                    System.currentTimeMillis() + 120_000L) != null)
    }

    /**
     * Retains batch choice and bounded visit state; native stock is persisted independently by the furnace.
     *
     * @author lare96
     */
    class FurnaceData : BotScriptData() {
        var bar = BarType.STEEL
        var prepared = false
        var deadline = 0L
        var failures = 0
        var supplyPlan: ProductionPlan? = null
        var shopPurchaseDeadline = 0L
        var remainingOre = -1
        var lastProgress = 0L
        var feeBalance = -1L
        var acquireOre = false
        var fundingStage = 0
        var fundingStartedAt = 0L
        override fun load(data: JsonObject) {
            bar = BarType.valueOf(data.get("bar").asString)
            prepared = data.get("prepared").asBoolean
            deadline = data.get("deadline").asLong
            failures = data.get("failures")?.asInt ?: 0
            supplyPlan = data.getAsJsonObject("supplies")?.let(ProductionPlan::load)
            shopPurchaseDeadline = data.get("shop_purchase_deadline")?.asLong ?: 0L
            remainingOre = data.get("remaining_ore")?.asInt ?: -1
            lastProgress = data.get("last_progress")?.asLong ?: 0L
            feeBalance = data.get("fee_balance")?.asLong ?: -1L
            acquireOre = data.get("acquire_ore")?.asBoolean ?: false
            fundingStage = data.get("funding_stage")?.asInt ?: 0
            fundingStartedAt = data.get("funding_started_at")?.asLong ?: 0L
            // A saved visit for one of the furnace jobs that the dwarves do ends at once.
            if (data.get("role")?.asString.let { it != null && it != "SMELTER" }) deadline = 0L
        }
        override fun save(data: JsonObject) {
            data.addProperty("bar", bar.name)
            data.addProperty("prepared", prepared)
            data.addProperty("deadline", deadline)
            data.addProperty("failures", failures)
            supplyPlan?.let { data.add("supplies", it.save()) }
            data.addProperty("shop_purchase_deadline", shopPurchaseDeadline)
            data.addProperty("remaining_ore", remainingOre)
            data.addProperty("last_progress", lastProgress)
            data.addProperty("fee_balance", feeBalance)
            data.addProperty("acquire_ore", acquireOre)
            data.addProperty("funding_stage", fundingStage)
            data.addProperty("funding_started_at", fundingStartedAt)
        }
    }

    constructor(bot: Bot, data: FurnaceData) : this(bot, data.bar, data.prepared, data.deadline, data.failures,
        data.supplyPlan, data.shopPurchaseDeadline, data.remainingOre, data.lastProgress,
        data.feeBalance, data.acquireOre, data.fundingStage, data.fundingStartedAt)
    private var fallback = false
    private var previous: List<Any?>? = null
    override val allowsCombatResponse = false
    private var roomTool = -1
    override fun allowsLoot(item: GroundItem): Boolean = item.id == roomTool && BlastFurnace.inside(item.position)

    private fun valid(): Boolean = System.currentTimeMillis() < deadline && isActionSafe() &&
        BlastFurnace.present(bot) && canWork(bot)

    private fun plan(includeOre: Boolean = true): List<Item>? =
        supplies(bot, selectedBar, includeOre && remainingOre != 0, deadline - System.currentTimeMillis(),
            if (remainingOre < 0) Int.MAX_VALUE else remainingOre / BlastFurnace.ingredients(selectedBar).sumOf { it.amount })

    /**
     * Returns the room's ore seller while this smelter has no complete recipe left in its bank or as notes.
     */
    private fun seller(): Shop? {
        if (bot.isEventBot || remainingOre >= 0 || trainingComplete() || BlastFurnace.ingredients(selectedBar)
                .all { owned(bot, it.id) - bot.inventory.computeAmountForId(it.id) >= it.amount }) return null
        return BlastFurnaceSupplies.seller(bot, selectedBar)
    }

    /**
     * Slots left for bars once the carried tools, the cooling bucket and coins are counted.
     */
    private fun barSlots(): Int {
        val tools = tools(bot).map { it.id }
        return bot.inventory.capacity() - tools.size - 1 -
            if (BlastFurnace.BUCKET in tools || BlastFurnace.WATER in tools) 0 else 1
    }

    private fun carriesBars(): Boolean = BarType.entries.any { bot.inventory.contains(it.id) }

    /**
     * Coins carried beyond the fees and coffer coins the rest of the visit needs.
     */
    private fun spendable(): Long = bot.inventory.computeAmountForId(995).toLong() -
        fees(bot, deadline - System.currentTimeMillis()).toLong() * BlastFurnace.FEE -
        cofferNeed(bot, deadline - System.currentTimeMillis())

    /**
     * Prices the next load from spendable coins. Bars already in the dispenser and the next load's bars must still
     * fit one inventory, so the later bank trip carries them all.
     */
    private fun nextLoad(shop: Shop): BlastFurnaceSupplies.SellerLoad? {
        if (carriesBars()) return null
        return BlastFurnaceSupplies.sellerLoad(bot, selectedBar, shop, bot.inventory.computeRemainingSize(), spendable())
            ?.takeIf { BlastFurnace.totalBars(bot) + it.bars <= barSlots() }
    }

    /**
     * Buys one load from Ordan through his normal shop. A partial purchase still goes on the belt and the
     * next load completes its recipe; stock bought by another player first ends in the normal restock.
     */
    private suspend fun buyLoad(shop: Shop, load: BlastFurnaceSupplies.SellerLoad): Boolean {
        val coins = bot.inventory.computeAmountForId(995)
        var bought = false
        if (handler.shop.travelToShop(shop) { valid() } != null) {
            for ((id, amount) in load.ore) {
                val target = bot.inventory.computeAmountForId(id) + amount
                while (bot.inventory.computeAmountForId(id) < target && handler.shop.canTradeWith(shop) &&
                    handler.shop.buyUpTo(shop, id, target - bot.inventory.computeAmountForId(id),
                        spendable().coerceIn(0L, Int.MAX_VALUE.toLong()).toInt())) bought = true
            }
            handler.widgets.clickCloseInterface()
        }
        bot.log("Blast Furnace: bought ${load.ore} from Ordan for ${coins - bot.inventory.computeAmountForId(995)} coins.")
        failures = if (bought) 0 else failures + 1
        return false
    }

    private fun hasShopSupply(targets: Map<Int, Int>, budget: Int, prices: Map<Int, Long>): Boolean =
        budget > 0 && targets.any { (id, amount) -> owned(bot, id) < amount &&
            BotSupplySources.quote(bot, id, 1)?.let {
                it.totalCoins <= budget && it.maximumUnitPrice <= (prices[id] ?: 0L)
            } == true }

    private fun spendingBudget(maximum: Long): Int = minOf(maximum,
        (owned(bot, 995) - maxOf(if (bot.smithing.staticLevel >= 60) 0L else BlastFurnace.FEE.toLong(), feeBalance) -
            COFFER_LOW).coerceAtLeast(0L))
        .coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()

    /**
     * Travels and stages purchase funds before the short shop-interaction clock starts.
     * The caller's saved absolute travel deadline prevents pauses or restarts extending the trip.
     */
    private suspend fun stageShop(targets: Map<Int, Int>, budget: Int, prices: Map<Int, Long>,
                                  travelDeadline: Long): Boolean {
        if (!hasShopSupply(targets, budget, prices)) return false
        val remaining = minOf(deadline, travelDeadline) - System.currentTimeMillis()
        if (remaining <= 0L) return false
        prepared = false
        return withTimeoutOrNull(remaining) {
            if (!isActionSafe() || !handler.webWalkTo(SubZone.HOME, radius = 2, attempts = 2,
                    bank = BankAccess.NONE, fallback = false)) return@withTimeoutOrNull false
            val funds = spendingBudget(budget.toLong())
            funds > 0 && bank(listOf(Item(995, funds)))
        } == true
    }

    /**
     * Purchases one finite ore basket through normal trades and stocked shops before committing to travel.
     * The same saved target, actual-spend allowance and absolute deadline survive child trades and restarts.
     */
    private suspend fun prepareSupplies(): Boolean {
        val ids = tools(bot).map { it.id } + BlastFurnace.ingredients(selectedBar).map { it.id }
        if (ids.any { id -> itemDef(id).notedId.orElse(-1).let { it >= 0 && bot.inventory.contains(it) } }) {
            if (!bank(emptyList())) return false
            prepared = false
        }
        if (pendingWork()) return retireSupplies()
        if (trainingGoal == SKILL_SMITHING)
            BotTrainingSupplies.remember(bot, SKILL_SMITHING, BlastFurnace.ingredients(selectedBar), carriedBatch = true)
        val purchase = supplyPlan
        if (purchase == null && plan() != null) return true
        if (remainingOre >= 0 && !acquireOre) return false
        val acquisition = purchase ?: BlastFurnaceSupplies.create(bot, selectedBar, tools(bot),
            minOf(deadline, System.currentTimeMillis() + TRAVEL_MILLIS + 2 * PURCHASE_MILLIS),
            feeBalance.coerceAtLeast(0L), if (remainingOre < 0) 100 else
                remainingOre / BlastFurnace.ingredients(selectedBar).sumOf { it.amount })
            ?.also { supplyPlan = it } ?: return false
        if (acquisition.supplyDeadline == 0L)
            acquisition.supplyDeadline = minOf(acquisition.deadline, System.currentTimeMillis() + PURCHASE_MILLIS)
        BotTradeIntentions.recordProductionPlan(bot, acquisition, this)
        fun supplied() = acquisition.targets().all { (id, amount) -> owned(bot, id) >= amount }
        if (!supplied() && System.currentTimeMillis() < acquisition.supplyDeadline) {
            for ((id, target) in acquisition.targets()) {
                if (owned(bot, id) >= target || !acquisition.attemptedMarketItems.add(id)) continue
                val remaining = acquisition.supplyDeadline - System.currentTimeMillis()
                if (remaining <= 0L) break
                val trade = TradeBotScript.buySpecific(bot, id, target, acquisition.supplyDeadline) ?: continue
                trade.duration = minOf(30_000L, remaining).milliseconds
                prepared = false
                bot.scriptStack.pushHead(trade)
                return false
            }
        }
        if (!acquisition.shopAttempted && !supplied() && System.currentTimeMillis() < acquisition.deadline &&
            hasShopSupply(acquisition.targets(), (acquisition.maximumCoins - acquisition.spentCoins)
                .coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
                acquisition.maximumUnitPrices)) {
            val budget = acquisition.remainingCoins.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            if (stageShop(acquisition.targets(), budget, acquisition.maximumUnitPrices, acquisition.deadline)) {
                if (shopPurchaseDeadline == 0L)
                    shopPurchaseDeadline = minOf(acquisition.deadline, System.currentTimeMillis() + PURCHASE_MILLIS)
                val remaining = shopPurchaseDeadline - System.currentTimeMillis()
                if (remaining > 0L) withTimeoutOrNull(remaining) {
                    handler.shop.obtainWantedItems(acquisition.targets(), spendingBudget(acquisition.remainingCoins),
                        acquisition.maximumUnitPrices)
                }
            }
            acquisition.shopAttempted = true
        }
        val ready = plan() != null
        if (!ready) bot.log("Blast Furnace: supply acquisition ended without a complete recipe.")
        return retireSupplies() && ready
    }

    private suspend fun retireSupplies(): Boolean {
        val acquisition = supplyPlan ?: return true
        BotTradeIntentions.clearProductionPlan(bot, acquisition, this)
        supplyPlan = null
        shopPurchaseDeadline = 0L
        return true
    }

    private fun pendingWork(): Boolean = pendingWork(bot)

    private fun carriedOre(): Boolean = BlastFurnace.ingredients(selectedBar).any { bot.inventory.contains(it.id) }

    /**
     * Raises the native fee for at least thirty minutes of access using ordinary profit scripts.
     * Each funding attempt runs at most once; an unfunded visit falls back to ordinary smelting.
     */
    private fun fundAccess(): Boolean {
        if (bot.isEventBot) return false
        val pay = if (oreWork(bot)) (COFFER_LOW - BlastFurnace.coffer(bot)).coerceAtLeast(0L) else 0L
        val needed = feeBalance.coerceAtLeast(0L) + pay
        if (needed <= 0L || owned(bot, 995) >= needed) return false
        if (trainingGoal == SKILL_SMITHING && remainingOre > 0) {
            val recipe = BlastFurnace.ingredients(selectedBar)
            val bars = remainingOre / recipe.sumOf { it.amount }
            BotTrainingSupplies.remember(bot, SKILL_SMITHING, recipe.map { Item(it.id, it.amount * bars) })
        }
        val job = when (fundingStage) {
            0 -> ThievingScriptFactory.goldScript(bot, 15.minutes)
            1 -> GoldAcquisitionCoordinator.liquidation(bot, 15.minutes)
            else -> null
        }
        fundingStage++
        if (job == null) {
            if (fundingStage == 1) return fundAccess()
            markStalled()
            return false
        }
        BotProductionMetrics.recordFurnace(FurnaceStage.FUNDING)
        fundingStartedAt = System.currentTimeMillis()
        bot.scriptStack.pushHead(job)
        return true
    }

    override suspend fun init(resumed: Boolean): Boolean {
        if (fundingStartedAt > 0L) {
            deadline += (System.currentTimeMillis() - fundingStartedAt).coerceIn(0L, 15.minutes.inWholeMilliseconds)
            fundingStartedAt = 0L
        }
        if (System.currentTimeMillis() >= deadline || failures >= 5 ||
            (!bot.isEventBot && !available(bot)) || !canWork(bot)) {
            // Coins left in the coffer of a bot in the room would go to the dwarves.
            return if (BlastFurnace.coffer(bot) > 0 && BlastFurnace.present(bot)) finishBanking() else true
        }
        if (fundAccess()) return true
        if (fallback) return true
        if (bot.isEventBot) {
            resetProgress()
            return !BlastFurnace.present(bot) || !BlastFurnace.hasAccess(bot)
        }
        val finished = withTimeoutOrNull((deadline - System.currentTimeMillis()).coerceAtLeast(1L)) {
            if (!prepareSupplies()) return@withTimeoutOrNull true
            if (!prepared || tools(bot).any { !bot.inventory.contains(it.id) }) {
                val plan = plan(!pendingWork()) ?: return@withTimeoutOrNull true
                if ((!bot.inventory.containsAll(plan) || remainingOre >= 0 && carriesBars()) &&
                    !bank(plan)) return@withTimeoutOrNull true
                prepared = true
            }
            withTimeoutOrNull(minOf(TRAVEL_MILLIS, (deadline - System.currentTimeMillis()).coerceAtLeast(1L))) {
                !returnToFurnace()
            } ?: true
        } ?: true
        if (finished) {
            if (!isPaused()) markStalled()
        }
        else {
            if (lastProgress == 0L) resetProgress()
            BotProductionMetrics.recordFurnace(FurnaceStage.ARRIVED)
            bot.log("Blast Furnace: arrived.")
        }
        return finished
    }

    private fun find(position: Position, vararg ids: Int): GameObject? =
        world.locator.findObjects(position, 0) { it.id in ids }.firstOrNull()

    private suspend fun click(position: Position, vararg ids: Int): Boolean = click(position, ids) { valid() }

    private suspend fun click(position: Position, ids: IntArray, allowed: () -> Boolean): Boolean {
        val obj = find(position, *ids) ?: return false
        return handler.interactions.approach(obj, timeout = 12.seconds, allowOutOfView = true, canContinue = allowed) &&
            handler.interactions.interact(1, obj, allowed)
    }

    private fun observe() {
        val state = listOf(BlastFurnace.totalOre(bot), BlastFurnace.totalBars(bot), BlastFurnace.beltCount(bot),
            BlastFurnace.hot(bot))
        if ((previous != null && state != previous) || lastProgress == 0L) lastProgress = System.currentTimeMillis()
        previous = state
    }

    override suspend fun run(): Boolean {
        if (!valid() || failures >= 5) {
            if (failures >= 5) markStalled()
            return finishBanking()
        }
        if (deadline - System.currentTimeMillis() < 90_000L && !pendingWork()) return finishBanking()
        if (remainingOre == 0 && !pendingWork() && !carriedOre()) return finishBanking()
        observe()
        if (System.currentTimeMillis() - lastProgress >= STALL_MILLIS) {
            bot.log("Blast Furnace: no production progress.")
            markStalled()
            return finishBanking()
        }
        if (!BlastFurnace.hasAccess(bot)) {
            if (bot.isEventBot) return true
            val renewed = withTimeoutOrNull(minOf(TRAVEL_MILLIS, (deadline - System.currentTimeMillis()).coerceAtLeast(1L))) {
                renewAccess()
            } == true
            if (!renewed) { markStalled(); return finishBanking() }
        }
        if (needsCoffer()) {
            val filled = withTimeoutOrNull(minOf(TRAVEL_MILLIS, (deadline - System.currentTimeMillis()).coerceAtLeast(1L))) {
                fillCoffer()
            } == true
            if (!filled) { markStalled(); return finishBanking() }
        }
        if (!carriedOre() && !oreWork(bot)) {
            val shop = seller()
            val load = shop?.let { nextLoad(it) }
            if (shop != null && load != null) return buyLoad(shop, load)
            if (BlastFurnace.totalBars(bot) == 0) return bot.isEventBot || restock()
        }
        val success = withTimeoutOrNull(if (bot.inventory.isFull && BlastFurnace.totalBars(bot) > 0)
                minOf(TRAVEL_MILLIS, (deadline - System.currentTimeMillis()).coerceAtLeast(1L)) else 30_000) {
            cycle()
        } == true
        failures = if (success) 0 else failures + 1
        delay(1.seconds)
        return false
    }

    /**
     * Whether ore is about to be smelted and the coffer is nearly empty.
     */
    private fun needsCoffer(): Boolean = BlastFurnace.coffer(bot) < COFFER_LOW &&
        cofferNeed(bot, deadline - System.currentTimeMillis()) > 0L && (carriedOre() || oreWork(bot))

    /**
     * Puts coins into the coffer from the inventory, after a bank trip when too few are carried.
     */
    private suspend fun fillCoffer(): Boolean {
        val need = cofferNeed(bot, deadline - System.currentTimeMillis())
        if (bot.inventory.computeAmountForId(995) < minOf(need, COFFER_LOW)) {
            val load = plan(remainingOre != 0 && !pendingWork()) ?: return false
            if (!bank(load) || !returnToFurnace()) return false
        }
        val amount = minOf(need, bot.inventory.computeAmountForId(995).toLong()).toInt()
        if (amount <= 0) return false
        val before = BlastFurnace.coffer(bot)
        if (!useCoffer(1, amount) || !waitFor(5.seconds) { BlastFurnace.coffer(bot) > before }) return false
        bot.log("Blast Furnace: put $amount coins into the coffer.")
        return true
    }

    /**
     * Picks an option of the coffer and enters [amount], while [allowed] holds.
     */
    private suspend fun useCoffer(option: Int, amount: Int, allowed: () -> Boolean = { valid() }): Boolean =
        click(BlastFurnace.COFFER, intArrayOf(BlastFurnace.COFFER_OBJECT), allowed) &&
            waitFor(10.seconds) { bot.overlays.has(OptionDialogue::class.java) } &&
            handler.widgets.clickDialogueOption(option) &&
            waitFor(5.seconds) { bot.overlays.has(NumberInput::class.java) } &&
            handler.widgets.enterAmount(amount)

    private fun markStalled() {
        if (!fallback) BotProductionMetrics.recordFurnace(FurnaceStage.STALLED)
        defer(bot)
        fallback = !bot.isEventBot
    }

    private fun resetProgress() {
        previous = null
        lastProgress = System.currentTimeMillis()
    }

    private suspend fun restock(): Boolean {
        prepared = false
        if (!trainingComplete() && !prepareSupplies()) {
            if (isPaused() || bot.scriptStack.current() !== this) return false
            markStalled()
            return finishBanking()
        }
        val plan = if (trainingComplete()) null else plan()
        if (plan == null) return finishBanking()
        val stocked = !carriesBars() && bot.inventory.containsAll(plan)
        if (stocked && seller() != null) {
            bot.log("Blast Furnace: Ordan cannot supply another load.")
            defer(bot)
            return finishBanking()
        }
        val ready = withTimeoutOrNull(minOf(TRAVEL_MILLIS,
            (deadline - System.currentTimeMillis()).coerceAtLeast(1L))) { (stocked || bank(plan)) && returnToFurnace() } == true
        if (!ready) { markStalled(); return finishBanking() }
        prepared = true
        resetProgress()
        return false
    }

    /**
     * Banks what is carried, with the coins left in the coffer if the bot is still in the furnace room.
     */
    private suspend fun finishBanking(): Boolean {
        retireSupplies()
        if (!bot.isEventBot && bot.state == EntityState.ACTIVE && isActionSafe() && !bot.inWilderness()) {
            withTimeoutOrNull(120_000) {
                val left = BlastFurnace.coffer(bot)
                if (bank(emptyList(), ending = true) && left > 0 && BlastFurnace.present(bot) &&
                    useCoffer(2, left) { isActionSafe() && BlastFurnace.present(bot) } && waitFor(5.seconds) { BlastFurnace.coffer(bot) == 0 }) {
                    bank(emptyList(), ending = true)
                }
            }
        }
        return true
    }

    private suspend fun returnToFurnace(): Boolean =
        (BlastFurnace.present(bot) || handler.webWalkTo(BlastFurnace.ENTRY, radius = 3, attempts = 2,
            bank = BankAccess.NONE, fallback = false)) && valid()

    private suspend fun renewAccess(): Boolean {
        if (feeBalance in 0 until BlastFurnace.FEE.toLong()) return false
        if (bot.inventory.computeAmountForId(995) < BlastFurnace.FEE) {
            val load = plan(remainingOre > 0 && !pendingWork()) ?: return false
            if (!bank(load)) return false
        }
        if (!returnToFurnace()) return false
        val foreman = world.locator.findNpcs(BlastFurnace.FOREMAN, 6) { it.id == 2553 }.firstOrNull() ?: return false
        if (!handler.interactions.approach(foreman, timeout = 10.seconds, allowOutOfView = true) { valid() }) return false
        // Stepping off the foreman's tile after the click closes his options, so one more click is allowed.
        val talking = (1..2).any {
            handler.interactions.interact(1, foreman) { valid() } &&
                waitFor(5.seconds) { bot.overlays.has(OptionDialogue::class.java) }
        }
        if (!talking || !handler.widgets.clickDialogueOption(1) || !waitFor(5.seconds) { BlastFurnace.hasAccess(bot) })
            return false
        if (feeBalance >= 0L) feeBalance -= BlastFurnace.FEE
        return handler.widgets.clickCloseInterface() && valid()
    }

    /**
     * Picks up a tool lying in the furnace room. A taken spawn is a normal wait for its respawn.
     */
    private suspend fun takeRoomTool(id: Int): Boolean {
        if (bot.isEventBot) return false
        val tool = world.locator.findItems(bot.position, 32) {
            it.id == id && it.state == EntityState.ACTIVE && it.isVisibleTo(bot) && BlastFurnace.inside(it.position)
        }.minByOrNull { bot.position.computeLongestDistance(it.position) } ?: return false
        roomTool = id
        try { return handler.loot.pickup(tool) { valid() } } finally { roomTool = -1 }
    }

    private suspend fun cycle(): Boolean {
        // The dwarves smelt what is on the belt, so the bot waits for its ore before it takes bars.
        val full = BarType.entries.any { BlastFurnace.barCount(bot, it) >= BlastFurnace.PRIMARY_LIMIT }
        if (remainingOre >= 0 && oreWork(bot) && !full) return waitForDwarves()
        if (seller() != null) {
            // Between Ordan loads, bars wait in the dispenser; taking them early would fill the inventory.
            if (carriedOre()) return loadBelt()
            if (oreWork(bot) && !full) return waitForDwarves()
        }
        if (BlastFurnace.hot(bot)) {
            if (!bot.inventory.containsAny(BlastFurnace.WATER, BlastFurnace.BUCKET) &&
                !takeRoomTool(BlastFurnace.BUCKET)) return waitForDwarves()
            if (!bot.inventory.contains(BlastFurnace.WATER) && !fillCoolingBucket()) return false
            val dispenser = find(BlastFurnace.DISPENSER, 9092, 9095) ?: return false
            return handler.inventory.useItem(BlastFurnace.WATER).onObject(dispenser) &&
                waitFor(5.seconds) { !BlastFurnace.hot(bot) }
        }
        if (BlastFurnace.totalBars(bot) > 0) {
            if (bot.inventory.isFull) {
                if (bot.isEventBot) return false
                // Saved mixed stock can exceed one inventory. Preserve it and make as many real bank trips
                // as the saved visit budget allows; never withdraw another ore batch during claim recovery.
                val plan = (if (seller() != null) plan() else null) ?: plan(false) ?: return false
                return bank(plan) && returnToFurnace()
            }
            if (!click(BlastFurnace.DISPENSER, 9092, 9093, 9096) ||
                !waitFor(5.seconds) { bot.overlays.has(BlastFurnaceInterface::class.java) }) return false
            val bar = BlastFurnaceInterface.order.first { BlastFurnace.barCount(bot, it) > 0 }
            val before = BlastFurnace.barCount(bot, bar)
            val result = handler.widgets.clickButton(BlastFurnaceInterface.ID, BlastFurnaceInterface.allButton(bar)) &&
                waitFor(5.seconds) { BlastFurnace.barCount(bot, bar) < before }
            handler.widgets.clickCloseInterface()
            return result
        }
        if (carriedOre()) return loadBelt()
        return waitForDwarves()
    }

    private suspend fun waitForDwarves(): Boolean {
        delay(1.seconds)
        return true
    }

    private suspend fun loadBelt(): Boolean {
        val ingredients = BlastFurnace.ingredients(selectedBar)
        fun carried() = ingredients.sumOf { bot.inventory.computeAmountForId(it.id) }
        val before = carried()
        if (!click(BlastFurnace.BELT, 9100) || !waitFor(5.seconds) { carried() < before }) return false
        if (remainingOre >= 0) remainingOre = (remainingOre - (before - carried())).coerceAtLeast(0)
        lastProgress = System.currentTimeMillis()
        return true
    }

    private suspend fun fillCoolingBucket(): Boolean {
        if (!click(BlastFurnace.SINK, 9143)) return false
        if (!waitFor(5.seconds) {
                bot.inventory.contains(BlastFurnace.WATER) || bot.overlays.has(MakeItemDialogue::class.java)
            }) return false
        if (bot.inventory.contains(BlastFurnace.WATER)) return true
        handler.widgets.clickMakeItem(0, 1)
        return waitFor(5.seconds) { bot.inventory.contains(BlastFurnace.WATER) }
    }

    /**
     * Consolidates owned supplies at a native bank without the banking handler's home/recovery fallback. A bot in the
     * furnace room uses its bank chest.
     * The actual second-click bank handler must acknowledge opening before deposits and withdrawals proceed.
     */
    private suspend fun bank(plan: List<Item>, ending: Boolean = false): Boolean {
        val allowed = { (ending || System.currentTimeMillis() < deadline) && !bot.inWilderness() && isActionSafe() }
        val chest = if (BlastFurnace.present(bot))
            find(BlastFurnace.BANK_CHEST, BlastFurnace.BANK_CHEST_OBJECT) else null
        val route = if (chest != null) BankFetch.Route.At { chest }
            else BankFetch.Route.Nearest(attempts = 1, native = true)
        return BankFetch.fetch(bot, route, allowed = allowed) {
            plan.forEach { exactly(it.id, it.amount) }
            bankRest()
        }.fetched &&
            bot.inventory.containsAll(plan)
    }

    override suspend fun finish() {
        if (!isPaused()) supplyPlan?.let { BotTradeIntentions.clearProductionPlan(bot, it, this) }
        if (bot.overlays.hasWindow()) output.sendCloseInterface()
        bot.actions.interruptWeak()
        bot.navigator.cancel()
        bot.walking.clear()
    }
    override suspend fun completed() {
        if (!fallback || !isActionSafe() || trainingComplete()) return
        val left = (deadline - System.currentTimeMillis()).milliseconds
        if (left > Duration.ZERO) {
            SmithingScriptFactory.alternative(bot, left, trainingGoal == SKILL_SMITHING, selectedBar)
                ?.let { bot.scriptStack.pushTail(it) }
        }
    }

    override fun snapshot() = FurnaceData().also {
        it.bar = selectedBar; it.prepared = prepared; it.deadline = deadline; it.failures = failures
        it.supplyPlan = supplyPlan
        it.shopPurchaseDeadline = shopPurchaseDeadline
        it.remainingOre = remainingOre
        it.lastProgress = lastProgress
        it.feeBalance = feeBalance
        it.acquireOre = acquireOre
        it.fundingStage = fundingStage
        it.fundingStartedAt = fundingStartedAt
    }
}
