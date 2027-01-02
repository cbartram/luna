package api.bot.script

import api.bot.action.trading.BotExchangeBook
import api.bot.action.sourcesForStock
import api.predef.itemDef
import engine.bot.economy.ItemSales
import engine.exchange.ExchangeDepth
import engine.exchange.OfferType
import io.luna.game.model.World
import io.luna.game.model.def.EquipmentDefinition
import io.luna.game.model.mob.bot.Bot
import game.bot.scripts.skills.AlchemyBotScript
import game.skill.magic.Rune
import game.skill.magic.lowHighAlch.AlchemyType
import java.util.WeakHashMap

/**
 * What a bot can really get for gear and goods that it could alch. A price only counts if somebody pays it: an open
 * offer to buy, else the guide price if the item was sold lately, else no more than a shop pays.
 *
 * Each item is looked up once in some minutes for the whole world. Game thread only.
 *
 * @author cbartram
 */
object AlchemyWorth {

    /** How long a look at an item holds. */
    private const val KEEP_MILLIS = 5 * 60_000L

    /**
     * A guide price of more than this many times the value of an item marks a rarity, which keeps its guide price.
     */
    private const val RARE_RATIO = 5L

    /**
     * Gear that no bot wears or buys, so that no price of it is ever one that a bot pays: whoever can cast alchs it,
     * and whoever cannot asks what an alcher pays.
     */
    internal val noBotBuys = hashSetOf(8118, 8121, 8124, 8157, 8178, 8181) // The Wilderness weapons of the revenants and what they become.

    /**
     * If a bot keeps a piece off the exchange to alch it: no bot buys it, and no open offer pays more than High Alchemy
     * does.
     */
    fun alchRather(bot: Bot, id: Int): Boolean =
        BotExchangeBook.open(bot) && id in noBotBuys && AlchemyPolicy.canHighAlch(bot) &&
            wanted(bot, id, AlchemyType.HIGH.coinPayout(itemDef(id)) -
                bot.world.economy.peekPrice(Rune.NATURE.id)) == 0L

    private class Look(val at: Long, val offers: List<ExchangeDepth.Level>, val otherwise: Long)

    private val looks = WeakHashMap<World, HashMap<Int, Look>>()

    private val cheap = WeakHashMap<World, Pair<Long, List<Int>>>()

    /** The gear and goods that somebody offers on the Grand Exchange for less than High Alchemy brings. */
    fun cheapOffers(bot: Bot): List<Int> {
        // The list is shared by all bots, so a bot without the exchange neither reads nor writes it.
        if (!BotExchangeBook.open(bot)) return emptyList()
        val now = System.currentTimeMillis()
        cheap[bot.world]?.takeIf { now - it.first < KEEP_MILLIS }?.let { return it.second }
        val ids = bot.world.exchange?.offers().orEmpty().asSequence()
            .filter { it.type == OfferType.SELL && it.price < AlchemyType.HIGH.coinPayout(itemDef(it.itemId)) }
            .map { it.itemId }.distinct().filter { covers(bot, it) }.toList()
        cheap[bot.world] = now to ids
        return ids
    }

    /**
     * If the rule applies to an item: gear and crafted goods. Supplies, stacks and rarities are worth their guide
     * price to a bot. It applies to no item of a bot that may not use the exchange.
     */
    fun covers(bot: Bot, id: Int): Boolean {
        if (!BotExchangeBook.open(bot)) return false
        val definition = itemDef(id)
        if (definition.isStackable || !definition.isTradeable || definition.value <= 0) return false
        if (EquipmentDefinition.ALL.get(id).isEmpty && !AlchemyBotScript.supportsLiquidation(id)) return false
        return id in noBotBuys || bot.world.economy.peekPrice(id) <= definition.value * RARE_RATIO
    }

    /** What one piece brings that no open offer takes. */
    fun otherwise(bot: Bot, id: Int): Long = look(bot, id).otherwise

    /** How many pieces the open offers take at more than [price] each. */
    fun wanted(bot: Bot, id: Int, price: Long): Long =
        look(bot, id).offers.filter { it.price > price }.sumOf { it.quantity.toLong() }

    /**
     * What a bot below High Alchemy asks at most for gear that does not sell, so that a bot that alchs can take it, or
     * `null` for anything else. It is cheap, since it is asked for everything that a bot could sell.
     */
    fun alcherPrice(bot: Bot, id: Int): Int? {
        if (bot.world.exchange?.isEnabled != true || AlchemyPolicy.canHighAlch(bot) ||
            !covers(bot, id) || id !in noBotBuys && ItemSales.soldLately(id)) return null
        val payout = AlchemyType.HIGH.coinPayout(itemDef(id)).toLong()
        // What an alcher is left with after the nature rune, less the part that pays for its trouble.
        val price = (payout - bot.world.economy.peekPrice(Rune.NATURE.id)) * 95 / 100
        return price.takeIf { it > 0 }?.toInt()
    }

    private fun look(bot: Bot, id: Int): Look {
        val now = System.currentTimeMillis()
        val kept = looks.getOrPut(bot.world) { HashMap() }
        kept[id]?.takeIf { now - it.at < KEEP_MILLIS }?.let { return it }
        // An account that has no offers asks, so that every open offer is seen.
        val offers = bot.world.exchange?.depth(id, OfferType.BUY, "", 1L)?.levels.orEmpty()
        val sold = id !in noBotBuys &&
            (ItemSales.soldLately(id, now) || bot.world.economy.getRecentTradeReference(id) != null)
        val otherwise = if (sold) bot.world.economy.peekPrice(id) else shopPays(bot, id)
        return Look(now, offers, otherwise).also { kept[id] = it }
    }

    /** The most that a shop pays for one piece now. */
    internal fun shopPays(bot: Bot, id: Int): Long {
        val general = itemDef(id).value / 10L
        val stocking = bot.world.shops.sourcesForStock(id)
            .filter { it.currency.id == 995 && it.npcSellers.isNotEmpty() }
            .maxOfOrNull { it.computeSellValue(id, 1).toLong() } ?: 0L
        return maxOf(general, stocking)
    }

    /** Looks again at everything on the next question. */
    internal fun forget(world: World) {
        looks.remove(world)
        cheap.remove(world)
    }
}
