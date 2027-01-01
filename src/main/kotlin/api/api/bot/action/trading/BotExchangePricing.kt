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
import io.luna.game.model.item.shop.Shop
import game.content.cookingGuild.CookingGuild
import game.content.fishingGuild.FishingGuild
import game.content.magicGuild.MagicGuild
import game.content.quests.Quest
import game.content.quests.QuestGates
import game.npc.spawn.falador.InitiateArmoury
import io.luna.game.model.mob.bot.Bot
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * How the prices of a bot on the Grand Exchange differ from bot to bot, how far they can go, what a bot sees of supply
 * and demand, and what it remembers about its own offers. [BotExchangeSelling.askingPrice] and
 * [BotExchangeBuying.biddingPrice] use it for the price of a new offer, and the reviews of the open offers for the next
 * one, by the rules of [BotExchangeRules].
 *
 * Nothing here draws a random number.
 *
 * * A first price is up to [SPREAD] percent off the guide price. A seller asks more than the guide and a buyer bids less,
 *   the more so the more patient it is, while a bot in a hurry goes the other way. Whoever comes later takes the best
 *   price that stands there, so if first prices lay on both sides of the guide, each trade would pull it one way.
 * * An offer that has not traded for about `exchange.bot_price_wait_minutes` is due for a step of about
 *   `exchange.bot_price_step` percent of its own price. The wait and the step differ from bot to bot and item to item.
 *   A bot that was away for longer takes the steps that it missed, at most `exchange.bot_price_catch_up` of them.
 * * No bot asks or bids more than `exchange.bot_price_limit` times what an item usually costs, or less than that part of
 *   it, see [within].
 * * A bot remembers the price that a step led to for [MEMORY_MILLIS], and what it last traded at for [TRADED_MILLIS], so
 *   that it does not start over.
 * * Merchants price their stock by rules of their own, which stay within [LIMIT] percent of the guide price.
 *
 * @author cbartram
 */
object BotExchangePricing {

    /** How far a first price can be from the guide price, in percent. */
    const val SPREAD = 10

    /** How far from the guide price the stock offers of a merchant go, and a shop can pay over it, in percent. */
    const val LIMIT = 20

    /** How much less than a shop asks a bot bids for a lasting want, and asks for what the shop sells, in percent. */
    const val SHOP_MARGIN = 5

    /** How long a bot remembers the price that a step led to. */
    const val MEMORY_MILLIS = 7 * 24 * 60 * 60_000L

    /** How long a merchant remembers the price of a step. */
    const val MERCHANT_MILLIS = 6 * 60 * 60_000L

    /** How long a bot starts at what it last traded an item at. */
    const val TRADED_MILLIS = 24 * 60 * 60_000L

    /** How long a price that was saved as a distance from the guide price counts. */
    private const val OFFSET_MILLIS = 6 * 60 * 60_000L

    private const val MOST_REMEMBERED = 64
    private const val NATURE_RUNE = 561
    private const val COINS = 995

    /** Entries of side, item, price, time and if it was traded at. */
    private val prices = Attr.string().persist("bot_exchange_last_prices")

    /** Entries of side, item, tenths of a percent off the guide price and time, which are only read. */
    internal val offsets = Attr.string().persist("bot_exchange_prices")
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

    /** [LIMIT] percent under and over the guide price. */
    fun lowest(guide: Long): Long = ceil(guide * (100 - LIMIT) / 100.0).toLong().coerceAtLeast(1L)

    fun highest(guide: Long): Long = floor(guide * (100 + LIMIT) / 100.0).toLong().coerceAtLeast(1L)

    /** The lowest and the highest price of an offer for one item, see [within]. */
    fun lowest(bot: Bot, itemId: Int, guide: Long): Long = within(bot, itemId, guide, 1L)

    fun highest(bot: Bot, itemId: Int, guide: Long): Long = within(bot, itemId, guide, Int.MAX_VALUE.toLong())

    /**
     * A price no further from what the item usually costs than `exchange.bot_price_limit` times, up or down. It keeps
     * prices from running away where bots raise what each other's goods cost to make. Where the guide is outside of that
     * already, the price is no further outside than the guide.
     */
    fun within(bot: Bot, itemId: Int, guide: Long, price: Long,
               limit: Int = Luna.settings().exchange().botPriceLimit()): Long {
        val usual = bot.world.economy.usualPrice(itemId)
        if (usual < 1) return price.coerceAtLeast(1L)
        return price.coerceIn(minOf(guide, BotExchangeRules.floorOf(usual, limit)).coerceAtLeast(1L),
            maxOf(guide, BotExchangeRules.capOf(usual, limit)))
    }

    /**
     * What this bot sees of supply and demand: how many of an item others offer to buy for at least half the guide price
     * or need now, and how many they offer to sell for at most twice of it. Offers further off are no real demand or
     * supply.
     */
    fun demand(bot: Bot, itemId: Int, guide: Long): BotExchangeRules.Demand {
        // No account counts for more of an item than it can buy of it.
        val most = bot.world.exchange?.buyLimit(itemId) ?: Int.MAX_VALUE
        val needed = BotExchangeNeeds.units(bot, itemId, most)
        val exchange = bot.world.exchange ?: return BotExchangeRules.Demand(needed, 0)
        fun units(type: OfferType, limit: Long) =
            exchange.units(itemId, type, bot.username, limit.coerceAtLeast(1L))
        return BotExchangeRules.Demand(units(OfferType.BUY, (guide + 1) / 2) + needed,
            units(OfferType.SELL, guide * 2))
    }

    /** How far the prices of a balanced item lean towards what it usually costs, in percent. */
    fun shift(bot: Bot, itemId: Int, guide: Long, demand: BotExchangeRules.Demand, own: Int): Double =
        demand.shift(guide, bot.world.economy.usualPrice(itemId), own)

    /** A little less than a shop asks, which is what somebody who has to compete with it offers at most. */
    fun below(shop: Long): Long = (shop - maxOf(1L, shop * SHOP_MARGIN / 100)).coerceAtLeast(1L)

    /** What one shop asks for one of an item that it deals in. */
    private class Asking(val shop: Shop, val price: Long)

    /** What the shops ask and pay for the items of one world, as long as that holds. */
    private class ShopBook(val world: WeakReference<World>, val shops: Int, val until: Long) {
        val asks = HashMap<Int, List<Asking>>()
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
     * What the shops ask for one of an item when they have [amount] of it between them, or `null` if they do not. It is
     * the price of the dearest one that is needed for that many. Only shops that the bot can go into count. A general
     * store only counts when it has all of them by itself.
     *
     * @param reachable If only shops that the bot can find its way to count, with general stores among them. Finding
     * the way is slow and prices are worked out for all that a bot could sell, so a seller does not look at that.
     */
    fun shopAsks(bot: Bot, itemId: Int, amount: Int = 1, reachable: Boolean = false): Long? {
        val dealers = book(bot.world).asks.getOrPut(itemId) {
            bot.world.shops.values().mapNotNull { shop ->
                if (shop.currency != Currency.COINS || shop.npcSellers.isEmpty()) return@mapNotNull null
                shop.computeBuyValue(shop.stockIdFor(itemId), 1).takeIf { it.isPresent && it.asInt > 0 }
                    ?.let { Asking(shop, it.asInt.toLong()) }
            }.sortedBy { it.price }
        }
        val wanted = amount.coerceAtLeast(1).toLong()
        var held = 0L
        for (dealer in dealers) {
            val shop = dealer.shop
            if (shop.isGeneralStore && !reachable) continue
            val slot = shop.items.computeIndexForId(shop.stockIdFor(itemId))
            val stock = (if (slot < 0) null else shop.items[slot])?.amount ?: 0
            if (stock < 1 || shop.isGeneralStore && stock < wanted) continue
            if (!mayEnter(bot, shop) || reachable && bot.actionHandler.shop.shopDistance(shop) == null) continue
            if (shop.isGeneralStore) return dealer.price
            held += stock
            if (held >= wanted) return dealer.price
        }
        return null
    }

    /** If the bot can go into a shop that only lets some in. */
    private fun mayEnter(bot: Bot, shop: Shop): Boolean = when (shop.name) {
        "Fishing Guild Shop." -> FishingGuild.canEnter(bot)
        "Pie Shop" -> CookingGuild.canEnter(bot)
        "Magic Guild Store (Runes and Staves)", "Magic Guild Store (Mystic Robes)" -> MagicGuild.canEnter(bot)
        InitiateArmoury.ARMOURY -> QuestGates.passes(bot, Quest.RECRUITMENT_DRIVE)
        else -> true
    }

    /** By how many percent this bot changes the price of an offer at one step. */
    fun stepPercent(bot: Bot, itemId: Int, percent: Int = Luna.settings().exchange().botPriceStep()): Double =
        percent * (0.6 + 0.8 * spreadOf(bot, itemId, 2))

    /** How many steps an offer of this bot is due for, at most `exchange.bot_price_catch_up`. */
    fun steps(bot: Bot, offer: ExchangeOffer, time: Long,
              most: Int = Luna.settings().exchange().botPriceCatchUp()): Int =
        BotExchangeRules.steps(time - movedAt(bot, offer, time), waitMillis(bot, offer.itemId), most)

    /** Keeps the price of an offer where it is until the next step is due. */
    fun hold(bot: Bot, offer: ExchangeOffer, time: Long) = saw(bot, offer, time, standingSince(bot, offer, time))

    /** When an offer was placed or last seen to have traded, however often it was held since. */
    fun standingSince(bot: Bot, offer: ExchangeOffer, time: Long): Long {
        val moved = movedAt(bot, offer, time)
        val entry = entries(bot, moves).firstOrNull { it[0] == offer.id.toString() }
        return entry?.getOrNull(3)?.toLongOrNull() ?: moved
    }

    private fun saw(bot: Bot, offer: ExchangeOffer, time: Long, since: Long = time) {
        val others = entries(bot, moves).filter { it[0] != offer.id.toString() }
        val entry = listOf(offer.id.toString(), offer.filled.toString(), time.toString(), since.toString())
        save(bot, moves, listOf(entry) + others)
    }

    /** By how many coins a merchant changes the price of an offer at one step. */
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

    /** When an offer was placed, held or last seen to have traded. */
    fun movedAt(bot: Bot, offer: ExchangeOffer, time: Long): Long {
        val entry = entries(bot, moves).firstOrNull { it[0] == offer.id.toString() }
        val seen = entry?.getOrNull(1)?.toIntOrNull()
        val since = entry?.getOrNull(2)?.toLongOrNull()
        if (seen != null && since != null && offer.filled <= seen) return since
        if (offer.filled == 0) return offer.placedAt
        saw(bot, offer, time)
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

    /** Keeps the price that a step leads to. */
    fun remember(bot: Bot, type: OfferType, itemId: Int, price: Int, now: Long = System.currentTimeMillis()) =
        keep(bot, type, itemId, price, now, false)

    /** Keeps what an offer traded at, which takes the place of the price of a step. */
    fun traded(bot: Bot, type: OfferType, itemId: Int, price: Int, now: Long = System.currentTimeMillis()) =
        keep(bot, type, itemId, price, now, true)

    private fun keep(bot: Bot, type: OfferType, itemId: Int, price: Int, now: Long, traded: Boolean) {
        if (price < 1) return
        val entry = listOf(type.name, itemId.toString(), price.toString(), now.toString(), if (traded) "1" else "0")
        save(bot, prices, listOf(entry) + remembered(bot, prices, type, itemId, false))
    }

    /**
     * The price that the bot remembers for an item, or `null`. A price saved as a distance from the guide price is read
     * by [guide].
     */
    fun rememberedPrice(bot: Bot, type: OfferType, itemId: Int, guide: Long,
                        now: Long = System.currentTimeMillis()): Long? {
        val entry = entries(bot, prices).firstOrNull { it.isFor(type, itemId) }
        if (entry != null) {
            val time = entry.getOrNull(3)?.toLongOrNull() ?: return null
            val kept = when {
                BotExchangeMerchant.trades(bot) -> MERCHANT_MILLIS
                entry.getOrNull(4) == "1" -> TRADED_MILLIS
                else -> MEMORY_MILLIS
            }
            return if (now - time >= kept) null else entry.getOrNull(2)?.toLongOrNull()
        }
        val old = entries(bot, offsets).firstOrNull { it.isFor(type, itemId) } ?: return null
        val time = old.getOrNull(3)?.toLongOrNull() ?: return null
        val tenths = old.getOrNull(2)?.toIntOrNull() ?: return null
        return if (now - time >= OFFSET_MILLIS || guide < 1) null else at(guide, tenths / 10.0).coerceAtLeast(1L)
    }

    /** Forgets the price of an item, so that the next offer starts over. */
    fun forget(bot: Bot, type: OfferType, itemId: Int) {
        for (attr in listOf(prices, offsets)) {
            if (entries(bot, attr).any { it.isFor(type, itemId) }) {
                save(bot, attr, remembered(bot, attr, type, itemId, false))
            }
        }
    }

    private fun remembered(bot: Bot, attr: Attribute<String>, type: OfferType, itemId: Int, matching: Boolean) =
        entries(bot, attr).filter { it.isFor(type, itemId) == matching }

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
