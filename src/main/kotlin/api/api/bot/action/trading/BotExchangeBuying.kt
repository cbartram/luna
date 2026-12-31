package api.bot.action.trading

import api.attr.Attr
import api.bot.action.BotExchangeStock
import api.bot.action.BotItemSources
import api.bot.action.BotSupplySources
import api.predef.*
import api.predef.ext.totalItemAmount
import engine.bot.coordinator.RangedTrainingPlan
import engine.bot.coordinator.skill.ProductionCatalogue
import engine.exchange.ExchangeOffer
import engine.exchange.OfferState
import engine.exchange.OfferType
import io.luna.Luna
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.def.ItemExchangeDefinition
import io.luna.game.model.def.WantedItemDefinition
import io.luna.game.model.def.WantedItemDefinition.WantedItemPriority
import io.luna.game.model.mob.attr.Attribute
import io.luna.game.model.mob.bot.Bot
import kotlin.math.floor
import kotlin.math.roundToLong

/**
 * Decides what a bot offers to buy on the Grand Exchange, for how much, and which of its buy offers it ends or moves to
 * another price.
 *
 * An open offer is only a hope. The want stays on the shopping list while the offer is open, so the bot can still get the
 * goods from a shop or another bot, see [BotExchangeStock]. It ends the offer at its next visit when the want is gone.
 * What keeps it from a second offer for the same want is the offer itself, by its item and by what the want is.
 *
 * What a bot wants and how much of it is decided by [BotTradeIntentions.purchases] and, for a temporary want, by
 * [BotTradeBuyingPolicy.demand]. An offer is one of these wants at a time, and each want has at most one offer:
 *
 * * Lasting wants go to the exchange: saved targets, temporary wants, training supplies, equipment, combat supplies and
 *   collections.
 * * Food, potions and the needs of one activity end after a while. They go there only while the bot has the least it
 *   needs, so that it goes on with something else while it waits. What it needs right now it buys as before.
 * * A bot never bids more than a shop that it can reach asks, or than making it costs. A general store only counts when
 *   it sells all that the bot is after. For a lasting want it bids a little less than the shop, since its offer does not
 *   stop it from buying there. For a short lived one a shop wins that sells all of it for no more than the bot would
 *   offer.
 * * A bot does not offer less than the lowest price that the steps of a seller lead to, which is under what a shop asks
 *   where that is little, see [BotExchangePricing].
 * * A bot pays what somebody asks who sells the item already, when that is not much more than it would bid, see
 *   [BotExchangeBook]. What it needs right now it only offers for when it is on sale there.
 * * An offer that nothing was sold to for a while moves up a step at its next visit, up to the shop, making it or
 *   [BotExchangePricing.LIMIT] percent above the guide price. Nobody sells the item when it got nothing there either. The
 *   bot then ends the offer and leaves the item alone for [GIVEN_UP_MILLIS].
 * * A bot wants many pieces of equipment that nobody sells. Those that nobody has traded lately take at most
 *   [QUIET_SLOTS] slots, so that the other slots and coins are left for supplies.
 * * At most the part `exchange.bot_buy_share` of the coins of a bot are in its buy offers. The reserve of
 *   [BotCashBudget] and [KEPT_COINS] coins never go into one, and neither does what it needs for its weapon or its
 *   Ranged kit, see [budget].
 *
 * The wants of the offers are saved with the bot, so that it ends only offers that it placed for them.
 *
 * Merchants offer for none of their wants, only for stock, see [BotExchangeMerchant].
 *
 * Nothing here draws a random number, and nothing here is asked while the exchange is closed to the bot.
 *
 * @author cbartram
 */
object BotExchangeBuying {

    /**
     * The kinds of wants, and if they end by themselves after a short while.
     */
    enum class Want(val label: String, val shortLived: Boolean = false) {
        SAVED("a saved target"),
        FOOD("its food", true),
        POTION("its potions", true),
        TRAINING("its training supplies"),
        ACTIVITY("what an activity needs", true),
        TEMPORARY("a temporary want"),
        GEAR("its equipment"),
        SUPPLY("its combat or collection supplies"),
        STOCK("its stock")
    }

    /**
     * One offer to buy that a bot means to place.
     *
     * @property key What the want is: offers with the same key are for the same want, such as two kinds of food.
     * @property target How many the bot wants to own.
     * @property shop What the cheapest shop that the bot can reach asks, and [making] what one costs to make.
     */
    data class Bid(val itemId: Int, val quantity: Int, val price: Int, val want: Want, val key: String,
                   val target: Int, val owned: Int, val guide: Long, val shop: Long?, val making: Long?) {
        val worth: Long get() = quantity.toLong() * price
    }

    /**
     * An offer that a bot means to end.
     *
     * @property givesUp If it leaves the item alone for a while after that.
     * @property sale The offer that takes the place of an ended sale, at another price.
     * @property bid The offer that takes the place of an ended buy offer, at another price.
     */
    data class Ending(val offerId: Long, val itemId: Int, val why: String, val givesUp: Boolean,
                      val type: OfferType = OfferType.BUY, val sale: BotExchangeSelling.Lot? = null,
                      val bid: Bid? = null) {
        /** The price of the offer that takes its place, or `null`. */
        val next: Int? get() = sale?.price ?: bid?.price
    }

    /** The want of one buy offer, as it is saved. */
    private data class Record(val itemId: Int, val quantity: Int, val price: Int, val want: Want, val target: Int,
                              val key: String) {
        fun isFor(offer: ExchangeOffer): Boolean = offer.type == OfferType.BUY && offer.itemId == itemId &&
            offer.quantity == quantity && offer.price == price
    }

    /** The coins of a bot that never go into offers, which pay its food, tolls and boats. */
    const val KEPT_COINS = 1_000L

    /** How many slots equipment takes at most that nobody has traded lately. */
    const val QUIET_SLOTS = 2

    /** How long a bot does not offer for an item, or does not offer it, after it gave up on it. */
    const val GIVEN_UP_MILLIS = 2 * 60 * 60_000L

    /** How long a trade of an item counts as lately. */
    private const val TRADED_MILLIS = 7 * 24 * 60 * 60_000L

    private const val COINS = 995
    private const val MOST_REMEMBERED = 32

    private val records = Attr.string().persist("bot_exchange_wants")
    private val givenUp = Attr.string().persist("bot_exchange_gave_up")
    private val unsold = Attr.string().persist("bot_exchange_unsold")

    /**
     * The offers that the bot can place now, the most urgent want first, at most [most] and none of the items [except].
     * Their price together fits into the coins that the bot can put into offers.
     */
    fun bids(bot: Bot, most: Int, except: Set<Int> = emptySet(), now: Long = System.currentTimeMillis(),
             share: Double = Luna.settings().exchange().botBuyShare(),
             minimum: Int = Luna.settings().exchange().botMinBid(),
             purchases: () -> List<WantedItemDefinition> = { BotTradeIntentions.purchases(bot, now) }): List<Bid> {
        // Merchants offer for stock that they sell again, and for nothing else.
        if (BotExchangeMerchant.trades(bot)) {
            return BotExchangeMerchant.bids(bot, most, except, now, share, minimum, purchases)
        }
        if (most < 1) return emptyList()
        var coins = budget(bot, share)
        // The wants are not worked out for a bot that could not pay for an offer.
        if (coins < minimum) return emptyList()
        val offers = BotExchangeStock.offers(bot)
        val standing = offers.filter { it.state == OfferState.OPEN || it.readyItems > 0 }
        val saved = records(bot)
        val taken = standing.filter { it.type == OfferType.BUY }.mapTo(HashSet()) { offer ->
            saved.firstOrNull { it.isFor(offer) }?.key ?: keyOf(bot, offer.itemId)
        }
        var untraded = standing.count { offer ->
            offer.type == OfferType.BUY && saved.firstOrNull { it.isFor(offer) }?.want == Want.GEAR &&
                !traded(bot, offer.itemId, now)
        }
        val bids = ArrayList<Bid>()
        for (wanted in wants(bot, purchases())) {
            if (bids.size >= most || coins < minimum) break
            val id = ItemDefinition.ALL.get(wanted.id).map { it.unnotedId.orElse(wanted.id) }.orElse(wanted.id)
            if (id == COINS || id in except || !ItemExchangeDefinition.canTrade(id) ||
                standing.any { it.itemId == id }) continue
            val want = kindOf(bot, id, now)
            val neededNow = want.shortLived && wanted.priority == WantedItemPriority.URGENT
            if (neededNow && BotExchangeBook.supply(bot, id, 1).isEmpty()) {
                bot.log("Grand Exchange: ${name(id)} for ${want.label} is needed now, so it is not offered for.")
                continue
            }
            val owned = bot.totalItemAmount(id)
            val target = when (want) {
                // The quantity to shop for is what one source has. An offer is for all that is missing.
                Want.FOOD -> BotFoodDemand.demand(bot, id)?.target ?: wanted.target
                Want.POTION -> BotPotionDemand.demand(bot, id, now = now)?.target ?: wanted.target
                else -> wanted.target
            }
            val missing = target - owned
            if (missing < 1) continue
            val key = keyOf(bot, id)
            if (key in taken) continue
            if (gaveUp(bot, id, now)) continue
            val quietGear = want == Want.GEAR && !traded(bot, id, now)
            if (quietGear && untraded >= QUIET_SLOTS) continue
            val guide = bot.world.economy.peekPrice(id)
            val making = makingCost(bot, id)
            val urgent = wanted.priority == WantedItemPriority.URGENT
            val lasting = !want.shortLived
            val bid = biddingPrice(bot, id, guide, making = making, urgent = urgent, lasting = lasting)
            if (bid < 1) continue
            val limit = bot.world.exchange?.leftToBuy(bot.username, id) ?: Int.MAX_VALUE
            val wantedNow = minOf(missing, limit)
            if (wantedNow < 1) continue
            val shop = shopPrice(bot, id, wantedNow)
            // A shop gives a short lived need what it asks for at once, so an offer is no use for it.
            if (!lasting) {
                val all = BotSupplySources.reachableQuote(bot, id, wantedNow)
                if (all != null && all.quantity >= wantedNow && all.maximumUnitPrice <= bid) {
                    bot.log("Grand Exchange: not offering for ${name(id)}, a shop sells all $wantedNow for " +
                        "${all.maximumUnitPrice} coins or less, and it would offer $bid.")
                    continue
                }
            }
            val first = biddingPrice(bot, id, guide, shop, making, urgent, lasting)
            val price = BotExchangeBook.bidMeeting(bot, id, guide, first, ceiling(guide, shop, making, lasting),
                minOf(wantedNow.toLong(), coins / first).toInt()) ?: first
            // No seller asks less than the steps of a sale lead to.
            if (price < minOf(BotExchangePricing.lowest(guide), shop?.let(BotExchangePricing::below) ?: Long.MAX_VALUE)) {
                bot.log("Grand Exchange: not offering for ${name(id)}, a shop or making it costs too little for an " +
                    "offer of $price, and sellers do not go so low.")
                continue
            }
            val payable = minOf(wantedNow.toLong(), coins / price).toInt()
            // An offer for the rest would come too late, and nobody fills one for an item without a source.
            val supplied = BotItemSources.exists(bot.world, id)
            val quantity = if (!neededNow && supplied) payable else
                BotExchangeBook.onSale(bot, id, price.toLong(), payable)?.quantity ?: 0
            if (quantity < 1 && !supplied) {
                bot.log("Grand Exchange: not offering for ${name(id)}, nothing gives more of it and nobody sells " +
                    "it for $price coins.")
            }
            if (quantity < 1 || quantity.toLong() * price < minimum) continue
            bids += Bid(id, quantity, price, want, key, target, owned, guide, shop, making)
            coins -= quantity.toLong() * price
            taken += key
            if (quietGear) untraded++
        }
        return bids
    }

    /**
     * What a bot offers for one of an item: a little off the guide price, see [BotExchangePricing.firstBidPercent], or
     * where the last step of its offer led to, and never more than [ceiling]. What others offer is not looked at here, see
     * [BotExchangeBook] for that.
     */
    fun biddingPrice(bot: Bot, itemId: Int, guide: Long = bot.world.economy.peekPrice(itemId), shop: Long? = null,
                     making: Long? = null, urgent: Boolean = false, lasting: Boolean = true): Int {
        if (guide < 1) return 0
        val percent = BotExchangePricing.rememberedPercent(bot, OfferType.BUY, itemId)
            ?: BotExchangePricing.firstBidPercent(bot, itemId, urgent)
        return minOf(BotExchangePricing.within(bot, itemId, guide, BotExchangePricing.at(guide, percent)),
            ceiling(guide, shop, making, lasting))
            .coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
    }

    /**
     * The most that a bot bids for one of an item: [BotExchangePricing.LIMIT] percent above the guide price, what
     * making it costs, or what a shop asks, for a lasting want a little less than that.
     */
    fun ceiling(guide: Long, shop: Long?, making: Long?, lasting: Boolean): Long {
        val shopMost = shop?.let { if (lasting) BotExchangePricing.below(it) else it }
        return minOf(BotExchangePricing.highest(guide), making ?: Long.MAX_VALUE, shopMost ?: Long.MAX_VALUE)
            .coerceAtLeast(1L)
    }

    /**
     * What the cheapest shop that the bot can reach asks for one of an item, or `null`. A general store only counts
     * when it sells all [quantity] that the bot is after.
     */
    internal fun shopPrice(bot: Bot, itemId: Int, quantity: Int): Long? = listOfNotNull(
        BotSupplySources.reachableQuote(bot, itemId, 1, generalStores = false)?.maximumUnitPrice,
        BotSupplySources.generalStores(bot, itemId, quantity).filter { it.second.quantity >= quantity }
            .minOfOrNull { it.second.maximumUnitPrice }
    ).minOrNull()

    /**
     * What one of an item costs to make for this bot at guide prices, by the cheapest recipe that its level allows, or
     * `null` if it can't make it. Tools are not part of the cost.
     */
    fun makingCost(bot: Bot, itemId: Int): Long? = ProductionCatalogue.byOutput[itemId].orEmpty().mapNotNull { entry ->
        val recipe = entry.describe(bot) ?: return@mapNotNull null
        if (itemId in recipe.materials || itemId in recipe.zeroValueByproducts ||
            recipe.materials.isEmpty() && recipe.coinCost == 0L ||
            bot.skill(recipe.skill).staticLevel < recipe.level) return@mapNotNull null
        var cost = recipe.coinCost
        for ((material, amount) in recipe.materials) {
            val price = bot.world.economy.peekPrice(material)
            if (price < 1) return@mapNotNull null
            cost += price * amount
        }
        val made = (recipe.products[itemId] ?: return@mapNotNull null) * recipe.productProbability
        if (made > 0.0) (cost / made).roundToLong().coerceAtLeast(1L) else null
    }.minOrNull()

    /** The coins that can still go into buy offers of this bot. */
    fun budget(bot: Bot, share: Double = Luna.settings().exchange().botBuyShare()): Long {
        if (!(share > 0.0)) return 0
        val coins = coins(bot)
        val held = BotExchangeStock.offers(bot).filter { it.type == OfferType.BUY }.sumOf { it.heldCoins }
        val part = floor((coins + held) * share).toLong() - held
        val free = minOf(part, BotCashBudget.optionalCoins(bot), coins - KEPT_COINS).coerceAtLeast(0L)
        // Offers must not leave the bot short for its weapon or Ranged kit, or it would end them to get the coins back.
        fun short(spent: Long) =
            BotGearDemand.needsFunding(bot, spent) || RangedTrainingPlan.needsFunding(bot, spent)
        if (free == 0L || !short(free)) return free
        if (short(0L)) return 0L
        // About the most that can be spent without being short, to a part in 32: more spent never makes a bot less
        // short, and each look takes a while.
        var fits = 0L
        var over = free
        while (over - fits > maxOf(1L, free / 32)) {
            val middle = fits + (over - fits) / 2
            if (short(middle)) over = middle else fits = middle
        }
        return fits
    }

    /**
     * The bid as it can be placed now, at the desks: for no more than the bot still misses and can still pay, or `null`
     * if its want is gone, has an offer by now or is too small to offer for.
     */
    fun stillWanted(bot: Bot, bid: Bid, now: Long = System.currentTimeMillis(),
                    minimum: Int = Luna.settings().exchange().botMinBid()): Bid? {
        val saved = records(bot)
        val offered = BotExchangeStock.offers(bot).any { offer ->
            (offer.state == OfferState.OPEN || offer.readyItems > 0) && (offer.itemId == bid.itemId ||
                saved.firstOrNull { it.isFor(offer) }?.key == bid.key)
        }
        if (offered || gone(bot, record(bid), now) != null) return null
        // Food and potions of another kind or size count too, so their need says how many are still missing.
        val target = when (bid.want) {
            Want.FOOD -> BotFoodDemand.demand(bot, bid.itemId)?.target
            Want.POTION -> BotPotionDemand.demand(bot, bid.itemId, now = now)?.target
            else -> null
        } ?: bid.target
        val owned = bot.totalItemAmount(bid.itemId)
        val room = if (bid.want == Want.STOCK) BotExchangeMerchant.room(bot, bid.itemId, bid.price) else Long.MAX_VALUE
        val wanted = minOf(bid.quantity.toLong(), (target - owned).toLong(), budget(bot) / bid.price, room).toInt()
        val quantity = if (BotItemSources.exists(bot.world, bid.itemId)) wanted else
            BotExchangeBook.onSale(bot, bid.itemId, bid.price.toLong(), wanted)?.quantity ?: 0
        val fitting = bid.copy(quantity = quantity, target = target, owned = owned)
        return fitting.takeIf { quantity > 0 && it.worth >= minimum }
    }

    /**
     * The open buy offers of the bot that it ends at its next visit, also those that it places again at a higher price.
     * A bot that is [short] of coins ends all that hold some. Only offers that were placed for a want are looked at.
     */
    fun endings(bot: Bot, short: Boolean, now: Long = System.currentTimeMillis()): List<Ending> {
        val saved = records(bot)
        if (saved.isEmpty()) return emptyList()
        val time = bot.world.exchange?.now() ?: return emptyList()
        val poor = short || coins(bot) < KEPT_COINS
        return BotExchangeStock.offers(bot).filter { it.type == OfferType.BUY && it.state == OfferState.OPEN }
            .sortedBy { it.id }.mapNotNull { offer ->
                val record = saved.firstOrNull { it.isFor(offer) } ?: return@mapNotNull null
                if (poor && offer.heldCoins > 0) {
                    val why = if (short) "it is short of coins" else "it has less than $KEPT_COINS coins"
                    return@mapNotNull Ending(offer.id, offer.itemId, why, true)
                }
                if (!BotItemSources.exists(bot.world, offer.itemId)) {
                    return@mapNotNull Ending(offer.id, offer.itemId, "nothing gives more of it", false)
                }
                val gone = gone(bot, record, now)
                if (gone != null) {
                    return@mapNotNull Ending(offer.id, offer.itemId, gone, record.want == Want.GEAR)
                }
                val guide = bot.world.economy.peekPrice(offer.itemId)
                if (guide < 1) return@mapNotNull null
                val due = BotExchangePricing.due(bot, offer, time)
                // Working out what the bot pays at most takes a while, so it is only done when there is a reason to.
                val met = BotExchangeBook.bidMeeting(bot, offer.itemId, guide, offer.price, Long.MAX_VALUE,
                    offer.remaining)
                if (due || met != null) raised(bot, offer, record, time, guide, due) else null
            }
    }

    /**
     * The higher price of a buy offer: what somebody asks who sells the item now, or the next step of one that is [due].
     * One that is due and pays the most already ends.
     */
    private fun raised(bot: Bot, offer: ExchangeOffer, record: Record, time: Long, guide: Long, due: Boolean): Ending? {
        val id = offer.itemId
        val minutes = (time - BotExchangePricing.movedAt(bot, offer, time)) / 60_000
        val shop = shopPrice(bot, id, offer.remaining)
        val most = if (record.want == Want.STOCK) BotExchangeMerchant.ceiling(bot, id, guide, shop)
            else minOf(ceiling(guide, shop, makingCost(bot, id), !record.want.shortLived),
                BotExchangePricing.highest(bot, id, guide))
        val met = BotExchangeBook.bidMeeting(bot, id, guide, offer.price, most, offer.remaining)
        if (met == null && !due) return null
        if (offer.price >= most) {
            return Ending(offer.id, id, "nobody has sold it any for $minutes minutes, and $most coins is the most " +
                "it pays (guide $guide)", true)
        }
        val price = met ?: minOf(most, offer.price + BotExchangePricing.step(bot, id, guide))
            .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        // At a higher price a merchant may only afford to have fewer of them.
        val quantity = if (record.want != Want.STOCK) offer.remaining else
            minOf(offer.remaining.toLong(), BotExchangeMerchant.room(bot, id, price)).toInt()
        if (quantity < 1) {
            return Ending(offer.id, id, "at $price coins it would have too much of its capital in it", true)
        }
        val owned = bot.totalItemAmount(id)
        val bid = Bid(id, quantity, price, record.want, record.key, record.target, owned, guide, null, null)
        val why = if (met != null) "somebody sells it for $met coins now (guide $guide)"
            else "nobody has sold it any for $minutes minutes (guide $guide)"
        return Ending(offer.id, id, why, false, bid = bid)
    }

    /** Remembers the want of an offer, before it is asked for. */
    fun remember(bot: Bot, bid: Bid) {
        val record = record(bid)
        save(bot, listOf(record) + records(bot).filter { it != record })
    }

    /** Forgets the want of an offer that was not placed. */
    fun forget(bot: Bot, bid: Bid) {
        save(bot, records(bot).filter { it != record(bid) })
    }

    /** Forgets the wants whose offers are no longer in a slot. */
    fun prune(bot: Bot) {
        val saved = records(bot)
        if (saved.isEmpty()) return
        val offers = BotExchangeStock.offers(bot)
        val kept = saved.filter { record -> offers.any { record.isFor(it) } }
        if (kept.size != saved.size) save(bot, kept)
    }

    /** Leaves an item alone for a while, after nobody sold it or the bot needed the coins. */
    fun giveUp(bot: Bot, itemId: Int, now: Long = System.currentTimeMillis()) = note(bot, givenUp, itemId, now)

    /** If the bot gave up on an item a while ago. */
    fun gaveUp(bot: Bot, itemId: Int, now: Long = System.currentTimeMillis()): Boolean =
        itemId in noted(bot, givenUp, now)

    /** Keeps an item off the exchange for a while, after nobody bought it. */
    fun keepOff(bot: Bot, itemId: Int, now: Long = System.currentTimeMillis()) = note(bot, unsold, itemId, now)

    /** The items that nobody bought from the bot a while ago. */
    fun unsold(bot: Bot, now: Long = System.currentTimeMillis()): Set<Int> = noted(bot, unsold, now).keys

    private fun note(bot: Bot, attr: Attribute<String>, itemId: Int, now: Long) {
        val entries = noted(bot, attr, now).toMutableMap()
        entries[itemId] = now
        bot.attributes()[attr] = entries.entries.sortedByDescending { it.value }.take(MOST_REMEMBERED)
            .joinToString(",") { "${it.key}:${it.value}" }
    }

    /** If anybody has bought or sold an item lately, as the guide price tells. */
    fun traded(bot: Bot, itemId: Int, now: Long = System.currentTimeMillis()): Boolean {
        val data = bot.world.economy.prices?.get(itemId) ?: return false
        return data.samples > 0 && now - data.lastUpdated < TRADED_MILLIS
    }

    /** What the bot goes shopping for, the most urgent first. */
    private fun wants(bot: Bot, purchases: List<WantedItemDefinition>): List<WantedItemDefinition> {
        val result = LinkedHashMap<Int, WantedItemDefinition>()
        for (wanted in purchases) result[wanted.id] = wanted
        for (temporary in bot.preferences.temporaryWantedItems.asSequence().toList()) {
            if (temporary.id in result) continue
            BotTradeBuyingPolicy.demand(bot, temporary.id)?.let { result[it.id] = it }
        }
        return result.values.sortedByDescending { it.priority.level }
    }

    private fun kindOf(bot: Bot, id: Int, now: Long): Want = when {
        BotTradeIntentions.explicitWantedTarget(bot, id) > bot.totalItemAmount(id) -> Want.SAVED
        BotFoodDemand.handles(bot, id) -> Want.FOOD
        BotPotionDemand.demand(bot, id, now = now) != null -> Want.POTION
        id in BotTrainingSupplies.stock(bot, now) -> Want.TRAINING
        BotTradeIntentions.recordedToolUpgrades(bot, now).any { it.itemId == id && it.fallback != null } -> Want.GEAR
        BotTradeIntentions.recordedSupplyPlans(bot, now).any { it.itemId == id } ||
            BotTradeIntentions.recordedToolUpgrades(bot, now).any { it.itemId == id } ||
            BotTradeIntentions.productionLimit(bot, id, now) != null -> Want.ACTIVITY

        bot.preferences.temporaryWantedItems.asSequence().any { it.id == id } -> Want.TEMPORARY
        engine.bot.gear.BotGearSelector.ALL_GEAR_IDS.value[id]?.index
            ?.let { it != io.luna.game.model.item.Equipment.AMMUNITION } == true -> Want.GEAR

        else -> Want.SUPPLY
    }

    /** Why the want of a record is gone, or `null` while the bot still has it. */
    private fun gone(bot: Bot, record: Record, now: Long): String? {
        val id = record.itemId
        val owned = bot.totalItemAmount(id)
        // Food of another kind counts towards the same need, so only the need itself says when it is met.
        if (record.want != Want.FOOD && record.want != Want.POTION && owned >= record.target) {
            return "it has $owned of the ${record.target} it wanted"
        }
        val wanted = when (record.want) {
            Want.FOOD -> BotFoodDemand.demand(bot, id) != null
            Want.POTION -> BotPotionDemand.demand(bot, id, now = now) != null
            Want.SAVED -> BotTradeIntentions.explicitWantedTarget(bot, id) > owned
            Want.TEMPORARY -> bot.preferences.temporaryWantedItems.asSequence().any { it.id == id }
            Want.TRAINING -> BotTrainingSupplies.stock(bot, now)[id]?.let { it.target() > owned } == true
            Want.ACTIVITY -> BotTradeIntentions.supplyDemand(bot, id, now) != null
            Want.GEAR -> !BotTradeBuyingPolicy.satisfiedEquipment(bot, id) &&
                BotGearDemand.forItem(bot, id)?.let { it.selected >= 0 && it.selected != id } != true

            Want.SUPPLY -> BotTradeIntentions.purchases(bot, now).any { it.id == id }
            Want.STOCK -> return BotExchangeMerchant.gone(bot, id, record.price, record.quantity, now)
        }
        return if (wanted) null else "${record.want.label} no longer asks for it"
    }

    private fun keyOf(bot: Bot, id: Int): String =
        BotTradeBuyingPolicy.groupKey(bot, id)?.toString() ?: "item$id"

    private fun coins(bot: Bot): Long = bot.inventory.computeNonDynamicAmountForId(COINS).toLong() +
        bot.bank.computeNonDynamicAmountForId(COINS)

    private fun record(bid: Bid) = Record(bid.itemId, bid.quantity, bid.price, bid.want, bid.target, bid.key)

    private fun records(bot: Bot): List<Record> {
        val attributes = bot.attributes()
        if (!attributes.has(records)) return emptyList()
        return attributes[records].split(';').mapNotNull { entry ->
            val fields = entry.split(',')
            if (fields.size != 6) return@mapNotNull null
            Record(fields[0].toIntOrNull() ?: return@mapNotNull null,
                fields[1].toIntOrNull() ?: return@mapNotNull null,
                fields[2].toIntOrNull() ?: return@mapNotNull null,
                Want.entries.find { it.name == fields[3] } ?: return@mapNotNull null,
                fields[4].toIntOrNull() ?: return@mapNotNull null, fields[5])
        }
    }

    private fun save(bot: Bot, saved: List<Record>) {
        bot.attributes()[records] = saved.take(MOST_REMEMBERED).joinToString(";") {
            "${it.itemId},${it.quantity},${it.price},${it.want.name},${it.target},${it.key}"
        }
    }

    private fun noted(bot: Bot, attr: Attribute<String>, now: Long): Map<Int, Long> {
        val attributes = bot.attributes()
        if (!attributes.has(attr)) return emptyMap()
        return attributes[attr].split(',').mapNotNull { entry ->
            val id = entry.substringBefore(':').toIntOrNull()
            val time = entry.substringAfter(':').toLongOrNull()
            if (id == null || time == null || now - time >= GIVEN_UP_MILLIS) null else id to time
        }.toMap()
    }

    private fun name(itemId: Int): String = itemDef(itemId).name
}
