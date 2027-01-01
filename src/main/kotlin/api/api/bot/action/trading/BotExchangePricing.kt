package api.bot.action.trading

import api.bot.script.AlchemyPolicy
import api.attr.Attr
import io.luna.game.model.mob.attr.Attribute
import api.bot.action.stockIdFor
import engine.exchange.ExchangeOffer
import engine.exchange.OfferType
import io.luna.Luna
import io.luna.game.model.World
import java.lang.ref.WeakReference
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.item.shop.Currency
import io.luna.game.model.mob.bot.Bot
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * How the prices of a bot on the Grand Exchange differ from bot to bot, how far they can go, and what a bot remembers
 * about its own offers. [BotExchangeSelling.askingPrice] and [BotExchangeBuying.biddingPrice] use it for the price of a
 * new offer, and the reviews of the open offers for the next one.
 *
 * A bot only knows what a player could know: the guide price, shops, what making or alchemy brings, and its own offers.
 * Nothing here looks at the offers of others, which is up to [BotExchangeBook], or draws a random number.
 *
 * * A first price is up to [SPREAD] percent off the guide price. A seller asks more than the guide and a buyer bids less,
 *   the more so the more patient it is, while a bot in a hurry goes the other way. Whoever comes later takes the best
 *   price that stands there, so if first prices lay on both sides of the guide, each trade would pull it one way.
 * * No bot helps to move a guide price further that is less than half or more than double of what the item usually costs,
 *   see [within].
 * * An offer that has not traded for about `exchange.bot_price_wait_minutes` is due for a step of about
 *   `exchange.bot_price_step` percent of the guide price. The wait and the step differ from bot to bot and item to item.
 * * No step goes further than [LIMIT] percent off the guide price, and no price below what else the goods would bring or
 *   above what else they would cost. Where a shop sells the item for less than that, both sides go by the shop: its
 *   price is what a buyer can get the item for, so a seller has to ask less, see [below].
 * * The price that a step leads to is kept as a distance from the guide price until the offer at that price is placed,
 *   for at most [MEMORY_MILLIS], so that a move which was cut off is not started over. An offer that has filled leaves
 *   nothing to remember: the next one begins at a first price again.
 *
 * @author cbartram
 */
object BotExchangePricing {

    /** How far a first price can be from the guide price, in percent. */
    const val SPREAD = 10

    /** How far from the guide price the steps of an offer go at most, in percent. */
    const val LIMIT = 20

    /** How much less than a shop asks a bot bids for a lasting want, and asks for what the shop sells, in percent. */
    const val SHOP_MARGIN = 5

    /** How long a bot remembers the price that a step led to, at most. */
    const val MEMORY_MILLIS = 6 * 60 * 60_000L

    private const val MOST_REMEMBERED = 64
    private const val NATURE_RUNE = 561
    private const val COINS = 995

    private val prices = Attr.string().persist("bot_exchange_prices")
    private val moves = Attr.string().persist("bot_exchange_moved")

    /** A number from 0 up to 1 that is always the same for one bot, item and [salt]. */
    private fun spreadOf(bot: Bot, itemId: Int, salt: Int): Double {
        // Names are spread over the whole range, also for items with numbers next to each other.
        val mixed = ((bot.usernameHash.hashCode() * 31 + itemId) * 31 + salt) * -0x61c88647
        return (mixed ushr 16) / 65536.0
    }

    /**
     * From 0, a bot in a hurry, to 1, a patient one: different from bot to bot and item to item, and more of it for a
     * confident and clever bot.
     */
    fun patience(bot: Bot, itemId: Int): Double {
        val trait = ((bot.personality.confidence + bot.personality.intelligence) / 2).coerceIn(0.0, 1.0)
        return trait * 0.3 + spreadOf(bot, itemId, 1) * 0.7
    }

    /**
     * How many percent off the guide price a bot first asks. One with less than [BotExchangeBuying.KEPT_COINS] coins
     * wants its coins soon and asks a little less than the guide.
     */
    fun firstSalePercent(bot: Bot, itemId: Int, hurried: Boolean): Double {
        val patience = patience(bot, itemId)
        return if (hurried) -SPREAD * (1.0 - patience) / 2 else SPREAD * patience
    }

    /**
     * How many percent off the guide price a bot first bids: a patient one below it, and one that needs the item
     * urgently above it.
     */
    fun firstBidPercent(bot: Bot, itemId: Int, urgent: Boolean): Double {
        val patience = patience(bot, itemId)
        return if (urgent) SPREAD * (1.0 - patience) else -SPREAD * patience
    }

    /** The percent of [guide] as coins. */
    fun at(guide: Long, percent: Double): Long = (guide * (100 + percent) / 100.0).roundToLong()

    /** The lowest and the highest price that steps of an offer can lead to, going by the guide price alone. */
    fun lowest(guide: Long): Long = ceil(guide * (100 - LIMIT) / 100.0).toLong().coerceAtLeast(1L)

    fun highest(guide: Long): Long = floor(guide * (100 + LIMIT) / 100.0).toLong().coerceAtLeast(1L)

    /** The same for one item, see [within]. */
    fun lowest(bot: Bot, itemId: Int, guide: Long): Long = within(bot, itemId, guide, lowest(guide))

    fun highest(bot: Bot, itemId: Int, guide: Long): Long = within(bot, itemId, guide, highest(guide))

    /**
     * A price for an item that does not lead its guide price away from what the item usually costs: from half to double of
     * that. Bots price by the guide, and their trades make the guide, so nothing else would stop a price that slides.
     * Where the guide is outside of that already, the price is no further outside than the guide.
     */
    fun within(bot: Bot, itemId: Int, guide: Long, price: Long): Long {
        val usual = bot.world.economy.usualPrice(itemId)
        if (usual < 1) return price
        return price.coerceIn(minOf(guide, (usual + 1) / 2), maxOf(guide, usual * 2))
    }

    /** A little less than a shop asks, which is what somebody who has to compete with it offers at most. */
    fun below(shop: Long): Long = (shop - maxOf(1L, shop * SHOP_MARGIN / 100)).coerceAtLeast(1L)

    /** What the shops ask and pay for the items of one world, as long as that holds. */
    private class ShopBook(val world: WeakReference<World>, val shops: Int, val until: Long) {
        val asks = HashMap<Int, Long>()
        val pays = HashMap<Int, Long>()
    }

    /** How long what the shops ask and pay is kept, since looking it up goes through all of them. */
    private const val BOOK_MILLIS = 60_000L

    private var book: ShopBook? = null

    private fun book(world: World): ShopBook {
        val now = System.currentTimeMillis()
        val shops = world.shops.values().size
        book?.takeIf { it.world.get() === world && it.shops == shops && now < it.until }?.let { return it }
        return ShopBook(WeakReference(world), shops, now + BOOK_MILLIS).also { book = it }
    }

    /**
     * What the cheapest shop that deals in an item asks for one, or `null` if none stocks it. General stores are left out:
     * what they have of an item is mostly a few that somebody sold them, at next to no price. Whether the bot can get to
     * the shop is not looked at, since finding the way is slow and prices are worked out for all that a bot could sell.
     */
    fun shopAsks(bot: Bot, itemId: Int): Long? = book(bot.world).asks.getOrPut(itemId) {
        bot.world.shops.values().mapNotNull { shop ->
            if (shop.currency != Currency.COINS || shop.npcSellers.isEmpty() || shop.isGeneralStore) {
                return@mapNotNull null
            }
            shop.computeBuyValue(shop.stockIdFor(itemId), 1).takeIf { it.isPresent && it.asInt > 0 }?.asInt
        }.minOrNull()?.toLong() ?: 0L
    }.takeIf { it > 0 }

    /** By how many coins this bot changes the price of an offer at one step. */
    fun step(bot: Bot, itemId: Int, guide: Long, percent: Int = Luna.settings().exchange().botPriceStep()): Long =
        (guide * percent * (0.6 + 0.8 * spreadOf(bot, itemId, 2)) / 100.0).roundToLong().coerceAtLeast(1L)

    /** After how long without a trade an offer of this bot is due for a step. */
    fun waitMillis(bot: Bot, itemId: Int,
                   minutes: Int = Luna.settings().exchange().botPriceWaitMinutes()): Long =
        (minutes * 60_000L * (0.75 + 0.5 * spreadOf(bot, itemId, 3))).toLong()

    /**
     * If an open offer has not traded for so long that its price moves. An offer that was filled partly counts from
     * when the bot first saw its last trade.
     */
    fun due(bot: Bot, offer: ExchangeOffer, time: Long): Boolean =
        time - movedAt(bot, offer, time) >= waitMillis(bot, offer.itemId)

    /** How long ago an offer was placed or last seen to have traded. */
    fun movedAt(bot: Bot, offer: ExchangeOffer, time: Long): Long {
        if (offer.filled == 0) return offer.placedAt
        val saved = entries(bot, moves)
        val entry = saved.firstOrNull { it[0] == offer.id.toString() }
        val seen = entry?.getOrNull(1)?.toIntOrNull()
        val since = entry?.getOrNull(2)?.toLongOrNull()
        if (seen != null && since != null && offer.filled <= seen) return since
        val others = saved.filter { it[0] != offer.id.toString() }
        save(bot, moves, listOf(listOf(offer.id.toString(), offer.filled.toString(), time.toString())) + others)
        return time
    }

    /** What the best paying shop pays for one of an item, or 0. It is not looked at if the bot can get there. */
    fun shopPayout(bot: Bot, itemId: Int): Long = book(bot.world).pays.getOrPut(itemId) {
        bot.world.shops.values().maxOfOrNull {
            if (it.currency != Currency.COINS || it.npcSellers.isEmpty() || !it.computeCanSell(itemId)) 0
            else it.quoteSale(itemId, 1)
        }?.toLong() ?: 0L
    }

    /** What high alchemy brings for one of an item, after the price of the nature rune that it takes. */
    fun alchemyValue(bot: Bot, itemId: Int): Long {
        if (itemId == COINS) return 0L
        val value = ItemDefinition.ALL.get(itemId).map { it.value }.orElse(0)
        val rune = bot.world.economy.peekPrice(NATURE_RUNE)
        return if (rune < 1) 0L else (floor(value * 0.6).toLong() - rune).coerceAtLeast(0L)
    }

    /**
     * The least that a bot asks for one of an item whatever its offer has done: enough to get at least what a shop pays
     * or high alchemy brings, also after the sales tax. A merchant also gets what a lot that it has not sold cost, see
     * [BotExchangeMerchant.unitCost]. 0 if none of these brings anything.
     */
    fun saleFloor(bot: Bot, itemId: Int): Long {
        // A seller that cannot cast High Alchemy leaves a part of what it brings to the one that does.
        val alchemy = alchemyValue(bot, itemId)
        val own = if (!BotExchangeBook.open(bot) || AlchemyPolicy.canHighAlch(bot)) alchemy else alchemy * 95 / 100
        val worth = maxOf(shopPayout(bot, itemId), own,
            BotExchangeMerchant.unitCost(bot, itemId))
        if (worth <= 0) return 0L
        var price = worth.coerceAtMost(Int.MAX_VALUE.toLong())
        // The tax grows with the price, so the price is raised until what is left of it is enough.
        repeat(8) {
            val tax = bot.world.exchange?.saleTax(itemId, price.toInt(), 1) ?: return price
            val short = worth + tax - price
            if (short <= 0) return price
            price = (price + short).coerceAtMost(Int.MAX_VALUE.toLong())
        }
        return price
    }

    /** Keeps the price that a step leads to, as tenths of a percent off the guide price. */
    fun remember(bot: Bot, type: OfferType, itemId: Int, price: Int, guide: Long,
                 now: Long = System.currentTimeMillis()) {
        if (guide < 1) return
        val offset = ((price - guide) * 1000.0 / guide).roundToInt()
        val entry = listOf(type.name, itemId.toString(), offset.toString(), now.toString())
        save(bot, prices, listOf(entry) + remembered(bot, type, itemId, false))
    }

    /** The distance from the guide price in percent that the last step led to, or `null`. */
    fun rememberedPercent(bot: Bot, type: OfferType, itemId: Int, now: Long = System.currentTimeMillis()): Double? {
        val entry = entries(bot, prices).firstOrNull { it.isFor(type, itemId) } ?: return null
        val time = entry.getOrNull(3)?.toLongOrNull() ?: return null
        if (now - time >= MEMORY_MILLIS) return null
        return entry.getOrNull(2)?.toIntOrNull()?.let { it / 10.0 }
    }

    /** Forgets the price of an item, so that the next offer starts over. */
    fun forget(bot: Bot, type: OfferType, itemId: Int) {
        if (rememberedPercent(bot, type, itemId) != null) save(bot, prices, remembered(bot, type, itemId, false))
    }

    private fun remembered(bot: Bot, type: OfferType, itemId: Int, matching: Boolean) =
        entries(bot, prices).filter { it.isFor(type, itemId) == matching }

    private fun List<String>.isFor(type: OfferType, itemId: Int) =
        getOrNull(0) == type.name && getOrNull(1) == itemId.toString()

    private fun entries(bot: Bot, attr: Attribute<String>): List<List<String>> {
        val attributes = bot.attributes()
        if (!attributes.has(attr)) return emptyList()
        return attributes[attr].split(';').filter { it.isNotEmpty() }.map { it.split(',') }
    }

    private fun save(bot: Bot, attr: Attribute<String>, entries: List<List<String>>) {
        bot.attributes()[attr] = entries.take(MOST_REMEMBERED).joinToString(";") { it.joinToString(",") }
    }
}
