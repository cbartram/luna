package api.bot.action.trading

import api.predef.itemDef
import game.bot.scripts.trading.TradeBotScript
import game.skill.farming.herb.HerbSeed
import game.skill.herblore.grindIngredient.Ingredient
import game.skill.herblore.identifyHerb.Herb
import game.skill.herblore.makePotion.FinishedPotion
import game.skill.herblore.makeUnfPotion.UnfPotion
import io.luna.game.model.World
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.mob.bot.Bot
import kotlin.time.Duration.Companion.minutes

/**
 * Names everything a brewer buys or prepares: herbs in every form, secondaries before and after grinding, and herb
 * seeds. The recipes are the source, because item names do not tell the herbs and unfinished potions apart.
 *
 * @author cbartram
 */
internal object HerbloreStock {

    /**
     * Left by every fire. Only serum 207 needs them, so they are no reason for a trip to the market.
     */
    private const val ASHES = 592

    /**
     * How long a buyer waits for the next seller to set out, in milliseconds. The first one may not get there.
     */
    private const val DELIVERY_INTERVAL = 3 * 60_000L

    /**
     * The herb seeds on offer that count as plenty.
     */
    private const val ENOUGH_SEEDS = 40

    /**
     * How long a seller stays with a buyer's market, including the way there.
     */
    private val DELIVERY_TIME = 8.minutes

    /**
     * The unnoted ids. Vials are left out, because they already trade in ordinary lots.
     */
    val ids: Set<Int> by lazy {
        buildSet {
            Herb.entries.forEach { add(it.id); add(it.identified) }
            UnfPotion.entries.forEach { add(it.id) }
            FinishedPotion.entries.forEach { add(it.secondary) }
            Ingredient.entries.forEach { add(it.id); add(it.newId) }
            HerbSeed.entries.forEach { add(it.seedId) }
            remove(ASHES)
        }
    }

    /**
     * What brewers make from it.
     */
    private val potions: Set<Int> by lazy { FinishedPotion.entries.mapTo(HashSet()) { it.id } }

    /**
     * Whether the item, or the item a bank note stands for, is Herblore stock.
     */
    operator fun contains(id: Int): Boolean = id in ids || unnoted(id) in ids

    /**
     * The nearest market where somebody asks for herbs, secondaries or potions the bot can spare, or `null`. There are a
     * dozen markets, so a few herbs and the one brewer who needs them would hardly ever meet by chance.
     */
    fun market(bot: Bot): BotMarketplace? {
        val spare = spare(bot)
        return if (spare.isEmpty()) null else nearest(bot, buyers(bot).filter { it.asksForAny(spare) })?.profitMarketplace()
    }

    /**
     * Sends the bot to a waiting buyer with something it asks for. Most bots own a few herbs and rarely think of selling
     * them, so without this a brewer waits in vain while dozens could help. One seller at a time sets out for a buyer.
     */
    fun delivery(bot: Bot, now: Long): TradeBotScript? {
        if (!BotMarketCooldown.ready(bot, BotTradePurpose.SELL, now)) return null
        val waiting = buyers(bot).filter { now >= it.nextDeliveryAt && it.asksForHerblore() }
        if (waiting.isEmpty()) return null
        val spare = spare(bot)
        if (spare.isEmpty()) return null
        val buyer = nearest(bot, waiting.filter { it.wanted(spare) != null }) ?: return null
        buyer.nextDeliveryAt = now + DELIVERY_INTERVAL
        return TradeBotScript(bot, BotTradePurpose.SELL, buyer.profitMarketplace(), DELIVERY_TIME,
            saleTarget = buyer.wanted(spare), suppliesOnly = true)
    }

    /**
     * What the bot owns in lots worth listing and does not need itself.
     */
    private fun spare(bot: Bot): List<Int> {
        val owned = (bot.inventory.filterNotNull() + bot.bank.filterNotNull()).asSequence().filter { !it.isDynamic }
            .map { unnoted(it.id) }.distinct().filter { it in ids || it in potions }
            .filter { sellable(bot, it, BotTradeManager.transferableAmount(bot, it)) }.toList()
        if (owned.isEmpty()) return owned
        val reserves = BotTradeIntentions.retainedStock(bot)
        return owned.filter { sellable(bot, it, BotTradeManager.saleableAmount(bot, it, emptyList(), reserves)) }
    }

    private fun buyers(bot: Bot): List<TradeBotScript> = BotMarketplace.entries.flatMap { it.tradingSessions() }
        .filterIsInstance<TradeBotScript>().filter { it.bot !== bot }

    private fun nearest(bot: Bot, buyers: List<TradeBotScript>): TradeBotScript? =
        buyers.sortedBy { it.profitMarketplace().arrival.computeLongestDistance(bot.position) }
            .firstOrNull { it.profitMarketplace().hasAvailableTradingSpot(bot) }

    /**
     * Whether the markets offer fewer herb seeds than a few farmers need for one round of their patches.
     */
    fun seedsShort(world: World): Boolean = NativeOutputDemand.traders(world).sumOf { trader ->
        HerbSeed.entries.sumOf { trader.profitGatheringSupply(it.seedId)?.item?.amount ?: 0 }
    } < ENOUGH_SEEDS

    /**
     * Whether the item is Herblore stock or a potion that brewers make.
     */
    fun isTraded(id: Int): Boolean = id in this || unnoted(id) in potions

    private fun sellable(bot: Bot, id: Int, amount: Int): Boolean =
        amount > 0 && itemDef(id).isTradeable && BotTradeManager.hasNativeSaleStock(bot, id, amount)

    private fun unnoted(id: Int): Int =
        if (id !in 0 until ItemDefinition.SIZE) id else ItemDefinition.ALL.get(id).map { it.unnotedId.orElse(id) }.orElse(id)
}
