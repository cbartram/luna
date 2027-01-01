package game.bot.scripts.trading

import api.bot.action.BotExchangeStock
import api.bot.action.BotShopClaims
import api.bot.script.DynamicBotScript
import api.predef.ext.totalItemAmount
import api.bot.action.trading.BotGearDemand
import api.bot.action.trading.BotSavingGoal
import api.bot.action.trading.BotTradeIntentions
import engine.bot.gear.BotGearProgression
import engine.controllers.Controllers.inWilderness
import io.luna.game.model.mob.bot.Bot

/**
 * Makes one bounded shopping attempt for recently unlocked gear after the current activity finishes.
 * Unavailable upgrades remain on the wanted list for later merchanting decisions.
 *
 * @author lare96
 */
class ObtainGearBotScript(bot: Bot, ids: Collection<Int>, private val stockTarget: Int? = null) : DynamicBotScript(bot) {

    /**
     * Gear discovered while this errand is pending, in discovery order.
     */
    private val wanted = LinkedHashSet(ids)

    /**
     * Updates the pending upgrades without scheduling another trip or retaining superseded gear.
     */
    fun replace(ids: Collection<Int>) {
        wanted.clear()
        wanted.addAll(ids)
    }

    /** An errand that ends without a purchase no longer keeps stock from others. */
    override suspend fun finish() {
        wanted.forEach { BotShopClaims.release(bot, it) }
    }

    override suspend fun run(): Boolean {
        if (bot.inWilderness()) return true
        val attempt = wanted.toSet()
        if (stockTarget != null) {
            val id = attempt.singleOrNull() ?: return true
            // What is on its way from the Grand Exchange is not bought at a shop as well.
            val target = BotExchangeStock.lower(bot, id, stockTarget)
            val missing = target - bot.totalItemAmount(id)
            val saved = BotSavingGoal.spendingLimit(bot, id).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            val budget = if (saved > 0) saved else BotGearDemand.equipmentAllowance(bot)
            val ceiling = minOf(budget.toLong(), BotGearDemand.priceCeiling(bot, id))
            if (missing > 0 && ceiling > 0 && BotGearDemand.usableNow(bot, id) &&
                (id in BotTradeIntentions.generatedEquipmentTargets(bot) ||
                    BotTradeIntentions.hasLiteralSupplyDemand(bot, id))) {
                val quote = BotShopClaims.quote(bot, id, missing)
                if (quote != null && quote.quantity >= missing && quote.maximumUnitPrice <= ceiling &&
                    quote.totalCoins <= budget) {
                    BotShopClaims.claim(bot, id, missing)
                    try {
                        handler.shop.obtainWantedItems(mapOf(id to target), budget,
                            mapOf(id to unitCeiling(quote.maximumUnitPrice, budget.toLong())))
                    } finally {
                        BotShopClaims.release(bot, id)
                    }
                    if (bot.totalItemAmount(id) < target) {
                        BotGearProgression.failedPurchase(bot, id)
                    } else {
                        if (saved > 0 && bot.inventory.contains(id)) handler.equipment.equip(id)
                        BotGearProgression.purchased(bot, id)
                    }
                } else {
                    BotGearProgression.emptyVisit(bot, id, "no shop within reach has it for $budget coins")
                }
            }
            return true
        }
        val missing = BotGearProgression.refreshUpgrades(bot, attempt)
        if (missing.isNotEmpty()) {
            val targets = BotTradeIntentions.generatedEquipmentTargets(bot)
            val selected = (targets + missing.filter { BotTradeIntentions.hasLiteralSupplyDemand(bot, it) })
                .filter { BotExchangeStock.lower(bot, it, 1) > 0 }.toSet()
            val coins = BotGearDemand.equipmentAllowance(bot)
            val ceilings = selected.mapNotNull { id ->
                val ceiling = minOf(coins.toLong(), BotGearDemand.priceCeiling(bot, id)).toInt()
                // Stock that others are on their way for is gone, so the price is the one of what they leave.
                val price = if (BotShopClaims.claimed(bot, id) == 0) BotGearDemand.sourcePrice(bot, id, ceiling)
                    else BotShopClaims.quote(bot, id, 1)?.maximumUnitPrice?.takeIf { it <= ceiling }
                price?.let { id to unitCeiling(it, ceiling.toLong()) }
            }.toMap()
            if (ceilings.isNotEmpty()) {
                val owned = ceilings.keys.associateWith { bot.totalItemAmount(it) }
                ceilings.keys.forEach { BotShopClaims.claim(bot, it, 1) }
                try {
                    handler.shop.obtainWantedItems(ceilings.keys.associateWith { 1 }, coins, ceilings)
                } finally {
                    ceilings.keys.forEach { BotShopClaims.release(bot, it) }
                }
                for ((id, before) in owned) {
                    bot.log(if (bot.totalItemAmount(id) > before) "Gear errand bought item $id."
                        else "Gear errand came back without item $id.")
                }
            }
        }
        wanted.removeAll(attempt)
        return wanted.isEmpty()
    }

    companion object {

        /**
         * The most that the errand pays for one: a tenth over the price it saw, since others buy from the same stock
         * while the bot walks there, and never more than [limit].
         */
        internal fun unitCeiling(seen: Long, limit: Long): Long = minOf(limit, seen + seen / 10)
    }
}
