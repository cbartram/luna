package api.bot.script

import api.attr.Attr
import api.bot.action.BotSupplySources
import api.bot.action.trading.BotCashBudget
import api.bot.action.trading.BotExchangeBook
import api.bot.action.trading.BotTradeIntentions
import api.bot.action.trading.BotTradePurpose
import api.predef.SKILL_MAGIC
import api.predef.ext.totalItemAmount
import api.predef.itemDef
import game.bot.scripts.trading.TradeBotScript
import game.skill.magic.Rune
import game.skill.magic.lowHighAlch.AlchemyType
import io.luna.game.model.mob.bot.Bot

/**
 * Quotes one finite alchemy basket from prepared native sellers and stocked shops, or from the gear that is offered
 * on the Grand Exchange for less than High Alchemy brings, of which any number is worth buying.
 *
 * @author lare96
 */
internal object AlchemyShopOpportunities {
    private const val MIN_CASTS = 100
    private const val RETRY_MILLIS = 10 * 60_000L
    private const val PLAN_MILLIS = 40 * 60_000L
    private val nextAttempt = Attr.long()

    fun attempted(bot: Bot, now: Long) {
        bot.attributes()[nextAttempt.attr] = now + RETRY_MILLIS
    }

    fun select(bot: Bot, type: AlchemyType, allowed: Set<Int>, profit: Boolean, maximumCasts: Int): ProductionPlan? {
        if (type != AlchemyType.HIGH || maximumCasts < MIN_CASTS) return null
        val batch = minOf(maximumCasts, ProductionEconomics.MAX_HIGH_ALCHEMY_OPERATIONS)
        val now = System.currentTimeMillis()
        if (now < bot.attributes()[nextAttempt.attr]) return null
        fun owned(id: Int) = bot.totalItemAmount(id).toLong()
        val budget = minOf((owned(995) * BotTradeIntentions.budgetFraction(bot, BotTradePurpose.BUY)).toLong(),
            BotCashBudget.optionalCoins(bot))
        if (budget < 1L) return null
        val runes = AlchemyPolicy.runeCosts(bot, type, AlchemyPolicy.resolveFireStaff(bot))
        val direct = TradeBotScript.preparedSaleQuotes(bot, allowed + runes.map { it.id })
        val inputs = allowed.asSequence().shuffled()
            .filter { owned(it) == 0L && itemDef(it).value > 0 && !AlchemyKeep.wouldKeep(bot, it) }
        // Nothing is bought that the bot would keep instead of casting on it.
        val offered = AlchemyWorth.cheapOffers(bot).shuffled().asSequence()
            .filter { owned(it) == 0L && !AlchemyKeep.wouldKeep(bot, it) }.mapNotNull { id ->
            val natures = runes.filter { it.id == Rune.NATURE.id }.sumOf { it.amount.toLong() }
            val most = type.coinPayout(itemDef(id)).toLong() - natures * bot.world.economy.getPrice(Rune.NATURE.id)
            // A bot that trains also buys what only pays for the spell.
            BotExchangeBook.onSale(bot, id, if (profit) most - 1L else most, batch)?.let { id to it }
        }.take(4).toMap()
        val available = (offered.keys.asSequence() + (direct.keys.asSequence().filter { it in allowed && owned(it) == 0L && !AlchemyKeep.wouldKeep(bot, it) } +
            inputs.filterNot(direct::containsKey).filter { BotSupplySources.quote(bot, it, 1) != null })
            .filterNot(offered::containsKey).take(12))
        val plans = available.mapNotNull { target ->
            val materials = linkedMapOf(target to 1)
            for (rune in runes) materials.merge(rune.id, rune.amount, Int::plus)
            val prices = HashMap<Int, Long>()
            var operations = batch
            val exchange = offered[target]
            val least = if (exchange == null) MIN_CASTS else 1
            for ((id, amount) in materials) {
                val stock = owned(id)
                val offer = direct[id]
                val shop = if (id == target && exchange != null) null else BotSupplySources.quote(bot, id, (if (exchange == null) batch else operations) * amount)
                val price = if (id == target && exchange != null) exchange.worst.toLong()
                    else listOfNotNull(offer?.price, shop?.maximumUnitPrice).minOrNull()
                val availableUnits = if (id == target && exchange != null) exchange.quantity.toLong() else
                    (offer?.takeIf { it.price == price }?.item?.amount ?: 0).toLong() +
                        (shop?.takeIf { it.maximumUnitPrice == price }?.quantity ?: 0)
                operations = minOf(operations, ((stock + availableUnits) / amount).coerceAtMost(batch.toLong()).toInt())
                if (operations < least) return@mapNotNull null
                val guide = bot.world.economy.getPrice(id).coerceAtLeast(1L)
                prices[id] = if (stock > 0L) maxOf(guide, price ?: 0L) else price ?: return@mapNotNull null
            }
            val payout = type.coinPayout(itemDef(target))
            if (payout == 0) return@mapNotNull null
            val recipe = ProductionRecipe("alchemy:${type.name}:$target", SKILL_MAGIC, type.level, materials,
                emptySet(), mapOf(995 to payout), type.xp)
            val quote = ProductionEconomics.quote(recipe, false, operations, Double.MAX_VALUE,
                materials.keys.associateWith(::owned), budget, prices, mapOf(995 to 1L), allowLoss = !profit)
                ?.takeIf { it.operations >= least } ?: return@mapNotNull null
            if (type == AlchemyType.HIGH && !AlchemyPolicy.coversHighAlchemyCost(
                    bot, quote.outputValue, quote.inputValue - prices.getValue(target))) return@mapNotNull null
            ProductionPlan(recipe, false, quote.operations, quote.maximumCoins, quote.maximumUnitPrices,
                now + PLAN_MILLIS)
        }.toList()
        return plans.randomOrNull()
    }
}
