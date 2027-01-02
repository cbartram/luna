package api.bot.action.trading

import api.attr.Attr
import api.bot.action.BotExchangeStock
import api.bot.action.BotItemSources
import api.bot.action.PkSpecialWeapons
import api.bot.script.BotCook
import api.predef.*
import api.predef.ext.totalItemAmount
import engine.bot.coordinator.RangedTrainingPlan
import engine.bot.coordinator.skill.ProductionCatalogue
import engine.exchange.ExchangeOffer
import engine.exchange.OfferState
import engine.exchange.OfferType
import game.content.revenantCaves.AncientArtefact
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
 * * An offer that nothing was sold to for a while moves up from its own price at the next visit, by more steps the
 *   longer that visit took and the more the item is wanted, see [BotExchangeRules]. It goes up to the shop, making it, the
 *   safety limit or what the bot has for one item. Nobody sells the item when it got nothing there either. The offer
 *   stays at that most for [AT_MOST_MILLIS], then the bot ends it and leaves the item alone for [GIVEN_UP_MILLIS].
 * * At most the part `exchange.bot_item_share` of the coins of a bot is in its offer for one item, so it offers to buy
 *   fewer the more one costs, see [itemLimit].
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

    /** How long a buy offer stays at the most that the bot pays before it ends. */
    const val AT_MOST_MILLIS = 24 * 60 * 60_000L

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
        // The wants are not worked out for a bot that could not pay for an offer. A saving goal has coins of its own.
        val saving = share > 0.0 && BotSavingGoal.current(bot) != null
        if (coins < minimum && !saving) return emptyList()
        var spent = 0L
        val offers = BotExchangeStock.offers(bot)
        val standing = offers.filter { it.state == OfferState.OPEN || it.readyItems > 0 }
        val saved = records(bot)
        val taken = standing.filter { it.type == OfferType.BUY }.mapTo(HashSet()) { offer ->
            saved.firstOrNull { it.isFor(offer) }?.key ?: keyOf(bot, offer.itemId)
        }
        var untraded = standing.count { offer ->
            offer.type == OfferType.BUY && saved.firstOrNull { it.isFor(offer) }?.want == Want.GEAR &&
                BotSavingGoal.limit(bot, offer.itemId) == null && !traded(bot, offer.itemId, now)
        }
        val bids = ArrayList<Bid>()
        for (wanted in wants(bot, purchases())) {
            if (bids.size >= most || coins < minimum && !saving) break
            val id = ItemDefinition.ALL.get(wanted.id).map { it.unnotedId.orElse(wanted.id) }.orElse(wanted.id)
            if (id == COINS || id in except || id in AncientArtefact.SELLABLE || !ItemExchangeDefinition.canTrade(id) ||
                standing.any { it.itemId == id }) continue
            // The goal piece and the stopgap are paid from what is saved for them, not from the part for buy offers.
            val goal = saving && BotSavingGoal.limit(bot, id) != null
            if (!goal && coins < minimum) continue
            val want = kindOf(bot, id, now)
            val neededNow = want.shortLived && wanted.priority == WantedItemPriority.URGENT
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
            if (neededNow && BotExchangeBook.supply(bot, id, 1).isEmpty()) {
                BotExchangeNeeds.note(bot, id, missing, now)
                bot.log("Grand Exchange: ${name(id)} for ${want.label} is needed now, so it is not offered for.")
                continue
            }
            if (gaveUp(bot, id, now)) continue
            val quietGear = want == Want.GEAR && !traded(bot, id, now)
            if (quietGear && !goal && untraded >= QUIET_SLOTS) continue
            val guide = bot.world.economy.peekPrice(id)
            val making = makingCost(bot, id)
            val urgent = wanted.priority == WantedItemPriority.URGENT
            val lasting = !want.shortLived
            val own = itemLimit(bot, id)
            val free = coins(bot) - KEPT_COINS - spent
            val available = minOf(if (goal) own else coins, free).coerceAtLeast(0L)
            if (goal && (available < minimum ||
                    available < firstPrice(bot, id, guide, shopPrice(bot, id, 1), making, lasting))) continue
            val bid = minOf(biddingPrice(bot, id, guide, making = making, urgent = urgent, lasting = lasting)
                .toLong(), own).toInt()
            if (bid < 1) continue
            val limit = bot.world.exchange?.leftToBuy(bot.username, id) ?: Int.MAX_VALUE
            val wantedNow = minOf(missing, limit)
            if (wantedNow < 1) continue
            // A shop only matters for as many as the bot can pay for.
            val affordable = maxOf(1, minOf(wantedNow.toLong(), available / bid, own / bid).toInt())
            val shop = shopPrice(bot, id, affordable)
            // A shop gives a short lived need what it asks for at once, so an offer is no use for it.
            if (!lasting && shop != null && shop <= bid) {
                bot.log("Grand Exchange: not offering for ${name(id)}, shops sell $affordable for $shop coins " +
                    "or less, and it would offer $bid.")
                continue
            }
            val demand = BotExchangePricing.demand(bot, id, guide)
            val shift = BotExchangePricing.shift(bot, id, guide, demand, wantedNow)
            val cap = minOf(own, demand.bidLimit(guide, wantedNow, shift))
            val first = finalCap(bot, id,
                minOf(biddingPrice(bot, id, guide, shop, making, urgent, lasting, shift).toLong(), cap)).toInt()
            if (first < 1) continue
            val most = finalCap(bot, id, minOf(ceiling(bot, id, guide, shop, making, lasting), cap))
            val chosen = BotExchangeBook.bidMeeting(bot, id, guide, first, most,
                minOf(wantedNow.toLong(), available / first).toInt()) ?: first
            // A shop may have the quantity at this price, and not the larger one that was affordable at a lower price.
            val count = minOf(wantedNow.toLong(), available / chosen, own / chosen).toInt()
            val price = shopCap(bot, id, chosen, count, lasting)?.toInt() ?: chosen
            // No seller asks less than what a shop pays or alchemy brings, and no bot less than the safety limit.
            if (price < maxOf(BotExchangePricing.lowest(bot, id, guide), BotExchangePricing.saleFloor(bot, id))) {
                bot.log("Grand Exchange: not offering for ${name(id)}, an offer of $price is less than sellers take.")
                continue
            }
            val payable = minOf(wantedNow.toLong(), available / price, own / price).toInt()
            // An offer for the rest would come too late, and nobody fills one for an item without a source.
            val supplied = BotItemSources.exists(bot.world, id)
            val quantity = if (!neededNow && supplied) payable else
                BotExchangeBook.onSale(bot, id, price.toLong(), payable)?.quantity ?: 0
            if (quantity < 1 && !supplied) {
                bot.log("Grand Exchange: not offering for ${name(id)}, nothing gives more of it and nobody sells " +
                    "it for $price coins.")
            }
            if (quantity < 1 || quantity.toLong() * price < minimum) continue
            // An offer that leaves the bot short for its weapon or Ranged kit would be ended to get the coins back.
            if (goal && short(bot, spent + quantity.toLong() * price)) continue
            bids += Bid(id, quantity, price, want, key, target, owned, guide, shop, making)
            spent += quantity.toLong() * price
            if (!goal) coins -= quantity.toLong() * price
            taken += key
            if (quietGear && !goal) untraded++
        }
        return bids
    }

    /**
     * What a bot offers for one of an item: a little off the guide price, see [BotExchangePricing.firstBidPercent], or
     * the price that it remembers, and never more than [ceiling]. What others offer is not looked at here, see
     * [BotExchangeBook] for that.
     */
    fun biddingPrice(bot: Bot, itemId: Int, guide: Long = bot.world.economy.peekPrice(itemId), shop: Long? = null,
                     making: Long? = null, urgent: Boolean = false, lasting: Boolean = true,
                     shift: Double = 0.0): Int {
        if (guide < 1) return 0
        val price = BotExchangePricing.rememberedPrice(bot, OfferType.BUY, itemId, guide)
            ?: BotExchangePricing.at(guide, BotExchangePricing.firstBidPercent(bot, itemId, urgent) + shift)
        return minOf(BotExchangePricing.within(bot, itemId, guide, price),
            ceiling(bot, itemId, guide, shop, making, lasting))
            .coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
    }

    /**
     * The most that a bot bids for one of an item: the safety limit, what making it costs, or what a shop asks, for a
     * lasting want a little less than that. [itemLimit] and [finalCap] come on top of it.
     */
    fun ceiling(bot: Bot, itemId: Int, guide: Long, shop: Long?, making: Long?, lasting: Boolean): Long {
        val shopMost = shop?.let { if (lasting) BotExchangePricing.below(it) else it }
        return minOf(BotExchangePricing.highest(bot, itemId, guide), BotExchangeRules.mostBid(guide),
            making ?: Long.MAX_VALUE, shopMost ?: Long.MAX_VALUE).coerceAtLeast(1L)
    }

    /**
     * The most that a bot has in its offer to buy one item: a part of its coins, those in its buy offers included. For
     * its goal piece or stopgap it is what it may spend on that, see [BotSavingGoal.limit], with the coins that are in
     * the offer for it, and never the [KEPT_COINS].
     */
    fun itemLimit(bot: Bot, itemId: Int, share: Double = Luna.settings().exchange().botItemShare()): Long {
        BotSavingGoal.limit(bot, itemId)?.let { limit ->
            val inOffer = BotExchangeStock.offers(bot)
                .filter { it.type == OfferType.BUY && it.itemId == itemId }.sumOf { it.heldCoins }
            return minOf(limit + inOffer, coins(bot) + inOffer - KEPT_COINS).coerceAtLeast(0L)
        }
        val held = BotExchangeStock.offers(bot).filter { it.type == OfferType.BUY }.sumOf { it.heldCoins }
        return BotExchangeRules.share(coins(bot) + held, share)
    }

    /** A limit on a bid that is applied after all others: a cook pays no more for raw fish than the meals bring. */
    private fun finalCap(bot: Bot, itemId: Int, price: Long): Long = minOf(price, BotCook.highestBid(bot, itemId))

    /**
     * What the shops that the bot can reach ask for one of an item when they have all [quantity] that it is after, or
     * `null`, see [BotExchangePricing.shopAsks].
     */
    internal fun shopPrice(bot: Bot, itemId: Int, quantity: Int): Long? =
        BotExchangePricing.shopAsks(bot, itemId, quantity, reachable = true)

    /**
     * What a bot first bids for one of an item as the guide price stands. A goal piece or stopgap is only offered for
     * while what the bot may spend on it covers that, so that its coins are not held by an offer that nobody takes.
     */
    private fun firstPrice(bot: Bot, itemId: Int, guide: Long, shop: Long?, making: Long?, lasting: Boolean): Long =
        minOf(BotExchangePricing.at(guide, BotExchangePricing.firstBidPercent(bot, itemId, false)),
            ceiling(bot, itemId, guide, shop, making, lasting))

    /**
     * What a bid of [price] for [quantity] comes down to because the shops have that many for less, or `null`. A larger
     * quantity costs no less there, so one look at the quantity of a bid is enough.
     */
    private fun shopCap(bot: Bot, itemId: Int, price: Int, quantity: Int, lasting: Boolean): Long? =
        if (quantity < 1) null else shopPrice(bot, itemId, quantity)
            ?.let { if (lasting) BotExchangePricing.below(it) else it }?.takeIf { it < price }

    /** If [amount] is over [most] by more than rounding: one coin or 1 percent. */
    private fun over(amount: Long, most: Long): Boolean = amount - most > maxOf(1L, most / 100)

    /**
     * What one of an item costs to make for this bot right now, by the cheapest recipe that its level allows and whose
     * materials it can buy for one batch, see [saleCost]. It is `null` if there is no such recipe, and making then
     * limits no bid. Tools are not part of the cost.
     */
    fun makingCost(bot: Bot, itemId: Int): Long? = ProductionCatalogue.byOutput[itemId].orEmpty().mapNotNull { entry ->
        val recipe = entry.describe(bot) ?: return@mapNotNull null
        if (itemId in recipe.materials || itemId in recipe.zeroValueByproducts ||
            recipe.materials.isEmpty() && recipe.coinCost == 0L ||
            bot.skill(recipe.skill).staticLevel < recipe.level) return@mapNotNull null
        var cost = recipe.coinCost
        for ((material, amount) in recipe.materials) {
            cost += saleCost(bot, material, amount) ?: return@mapNotNull null
        }
        val made = (recipe.products[itemId] ?: return@mapNotNull null) * recipe.productProbability
        if (made > 0.0) (cost / made).roundToLong().coerceAtLeast(1L) else null
    }.minOrNull()

    /**
     * What [amount] of an item costs that is on sale now, at the desks or in the shops that the bot can reach, whichever
     * is less, or `null` if neither has that many.
     */
    private fun saleCost(bot: Bot, itemId: Int, amount: Int): Long? {
        val desks = BotExchangeBook.onSale(bot, itemId, Int.MAX_VALUE.toLong(), amount)
            ?.takeIf { it.quantity >= amount }?.levels?.sumOf { it.price.toLong() * it.quantity }
        val shops = shopPrice(bot, itemId, amount)?.let { it * amount }
        return listOfNotNull(desks, shops).minOrNull()
    }

    /**
     * The coins that can still go into buy offers of this bot. Offers for its goal piece or stopgap are left out of
     * them, so that supplies are offered for as without a goal.
     */
    fun budget(bot: Bot, share: Double = Luna.settings().exchange().botBuyShare()): Long {
        if (!(share > 0.0)) return 0
        val coins = coins(bot)
        val held = BotExchangeStock.offers(bot)
            .filter { it.type == OfferType.BUY && BotSavingGoal.limit(bot, it.itemId) == null }.sumOf { it.heldCoins }
        val part = floor((coins + held) * share).toLong() - held
        val free = minOf(part, BotCashBudget.optionalCoins(bot), coins - KEPT_COINS).coerceAtLeast(0L)
        // Offers must not leave the bot short for its weapon or Ranged kit, or it would end them to get the coins back.
        if (free == 0L || !short(bot, free)) return free
        if (short(bot, 0L)) return 0L
        // About the most that can be spent without being short, to a part in 32: more spent never makes a bot less
        // short, and each look takes a while.
        var fits = 0L
        var over = free
        while (over - fits > maxOf(1L, free / 32)) {
            val middle = fits + (over - fits) / 2
            if (short(bot, middle)) over = middle else fits = middle
        }
        return fits
    }

    /** If the bot would be short for its weapon or Ranged kit without [spent] coins. */
    private fun short(bot: Bot, spent: Long): Boolean =
        BotGearDemand.needsFunding(bot, spent) || RangedTrainingPlan.needsFunding(bot, spent)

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
        if (offered) return null
        if (gone(bot, record(bid), now) != null) {
            BotExchangePricing.forget(bot, OfferType.BUY, bid.itemId)
            return null
        }
        // Food and potions of another kind or size count too, so their need says how many are still missing.
        val target = when (bid.want) {
            Want.FOOD -> BotFoodDemand.demand(bot, bid.itemId)?.target
            Want.POTION -> BotPotionDemand.demand(bot, bid.itemId, now = now)?.target
            else -> null
        } ?: bid.target
        val owned = bot.totalItemAmount(bid.itemId)
        val room = if (bid.want == Want.STOCK) BotExchangeMerchant.room(bot, bid.itemId, bid.price) else Long.MAX_VALUE
        val own = if (bid.want == Want.STOCK) Long.MAX_VALUE else itemLimit(bot, bid.itemId)
        val goal = bid.want != Want.STOCK && Luna.settings().exchange().botBuyShare() > 0.0 &&
            BotSavingGoal.limit(bot, bid.itemId) != null
        val available = if (!goal) budget(bot) else if (short(bot, bid.price.toLong())) 0L else own
        val wanted = minOf(bid.quantity.toLong(), (target - owned).toLong(), available / bid.price, own / bid.price,
            room).toInt()
        val quantity = if (BotItemSources.exists(bot.world, bid.itemId)) wanted else
            BotExchangeBook.onSale(bot, bid.itemId, bid.price.toLong(), wanted)?.quantity ?: 0
        val fitting = bid.copy(quantity = quantity, target = target, owned = owned)
        return fitting.takeIf { quantity > 0 && it.worth >= minimum }
    }

    /**
     * The open buy offers of the bot that it ends at its next visit, also those that it places again at another price or
     * with fewer items.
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
                    BotExchangePricing.forget(bot, OfferType.BUY, offer.itemId)
                    return@mapNotNull Ending(offer.id, offer.itemId, gone, record.want == Want.GEAR)
                }
                val guide = bot.world.economy.peekPrice(offer.itemId)
                if (guide < 1) return@mapNotNull null
                val due = BotExchangePricing.due(bot, offer, time)
                // Working out what a merchant pays at most takes a while, so it is only done when there is a reason to.
                if (record.want == Want.STOCK && !due && BotExchangeBook.bidMeeting(bot, offer.itemId, guide,
                        offer.price, Long.MAX_VALUE, offer.remaining) == null) null
                else raised(bot, offer, record, time, guide, due)
            }
    }

    /**
     * The offer that takes the place of a buy offer: at what somebody asks who sells the item now, or after the steps of
     * one that is [due]. One of a bot other than a merchant that is over what the bot pays now, for one or for all of it,
     * comes down to that, or ends. One that is due and has paid the most for [AT_MOST_MILLIS] ends.
     */
    private fun raised(bot: Bot, offer: ExchangeOffer, record: Record, time: Long, guide: Long, due: Boolean): Ending? {
        val id = offer.itemId
        val waited = time - BotExchangePricing.movedAt(bot, offer, time)
        val minutes = waited / 60_000
        val merchant = record.want == Want.STOCK
        // A shop only matters for as many as the bot can pay for.
        val affordable = if (merchant) offer.remaining else
            maxOf(1, minOf(offer.remaining.toLong(), itemLimit(bot, id) / offer.price.coerceAtLeast(1)).toInt())
        val shop = shopPrice(bot, id, affordable)
        val own = if (merchant) Long.MAX_VALUE else itemLimit(bot, id)
        if (!merchant && BotSavingGoal.limit(bot, id) != null && own < firstPrice(bot, id, guide,
                shopPrice(bot, id, 1), makingCost(bot, id), !record.want.shortLived)) {
            return Ending(offer.id, id, "what it may spend on it, $own coins, is under a first bid (guide $guide)",
                false)
        }
        val demand = BotExchangePricing.demand(bot, id, guide)
        val shift = BotExchangePricing.shift(bot, id, guide, demand, offer.remaining)
        val most = if (merchant) BotExchangeMerchant.ceiling(bot, id, guide, shop) else finalCap(bot, id,
            minOf(ceiling(bot, id, guide, shop, makingCost(bot, id), !record.want.shortLived), own,
                demand.bidLimit(guide, offer.remaining, shift)))
        val next = when {
            !due -> offer.price.toLong()
            merchant -> offer.price + BotExchangePricing.step(bot, id, guide)
            else -> BotExchangeRules.raise(offer.price.toLong(), BotExchangePricing.stepPercent(bot, id),
                demand.market(offer.remaining).buyer,
                BotExchangePricing.steps(bot, offer, time))
        }.coerceAtMost(most)
        val met = BotExchangeBook.bidMeeting(bot, id, guide, offer.price, most, offer.remaining, next)
        val dear = !merchant && over(offer.price.toLong(), most)
        // The coins of a bot go up and down, so all of an offer has more room than its price for one.
        val heavy = !merchant && offer.price.toLong() * offer.remaining - own > own / 5
        if (met == null && !due && !dear && !heavy) return null
        if (met == null && !dear && !heavy && offer.price >= most) {
            // A merchant does not wait at its most.
            if (!merchant && waited < AT_MOST_MILLIS) return null
            return Ending(offer.id, id, "nobody has sold it any for $minutes minutes, and $most coins is the most " +
                "it pays (guide $guide)", true)
        }
        val chosen = (met?.toLong() ?: next).coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
        // At a higher price a bot may only afford to have fewer of them.
        fun fitting(price: Int) = minOf(offer.remaining.toLong(),
            if (merchant) BotExchangeMerchant.room(bot, id, price) else own / price).toInt()
        val cap = if (merchant) null else shopCap(bot, id, chosen, fitting(chosen), !record.want.shortLived)
        val price = cap?.toInt() ?: chosen
        val quantity = fitting(price)
        if ((dear || cap != null) &&
            price < maxOf(BotExchangePricing.lowest(bot, id, guide), BotExchangePricing.saleFloor(bot, id))) {
            return Ending(offer.id, id, "it pays $price coins at most now, which is less than sellers take " +
                "(guide $guide)", true)
        }
        if (!dear && !heavy && price == offer.price && quantity == offer.remaining) return null
        if (quantity < 1) {
            return Ending(offer.id, id, "at $price coins it would have too many coins in it", true)
        }
        val owned = bot.totalItemAmount(id)
        val bid = Bid(id, quantity, price, record.want, record.key, record.target, owned, guide, null, null)
        val why = if (cap != null) "shops have $quantity of it for little more than $price coins (guide $guide)"
            else if (dear) "it bid more than the $most coins that it pays now (guide $guide)"
            else if (met != null) "somebody sells it for $met coins now (guide $guide)"
            else if (heavy) "it had more coins in it than the bot has in one item now (guide $guide)"
            else "nobody has sold it any for $minutes minutes (guide $guide)"
        return Ending(offer.id, id, why, false, bid = bid)
    }

    /** Remembers the want of an offer, before it is asked for. */
    fun remember(bot: Bot, bid: Bid) {
        BotExchangeNeeds.met(bot, bid.itemId)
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
        // The goal piece goes first, also when the shopping list leaves it out for another piece of its slot.
        val goal = BotSavingGoal.current(bot)?.itemId?.let { id -> result.remove(id) ?: WantedItemDefinition(id, -1, 1,
            -1, -1, WantedItemPriority.HIGH, WantedItemDefinition.DEFAULT_TAGS) }
        return listOfNotNull(goal) + result.values.sortedByDescending { it.priority.level }
    }

    private fun kindOf(bot: Bot, id: Int, now: Long): Want = when {
        BotTradeIntentions.explicitWantedTarget(bot, id) > bot.totalItemAmount(id) -> Want.SAVED
        BotFoodDemand.handles(bot, id) -> Want.FOOD
        BotPotionDemand.demand(bot, id, now = now) != null -> Want.POTION
        id in BotTrainingSupplies.stock(bot, now) -> Want.TRAINING
        BotTradeIntentions.recordedToolUpgrades(bot, now).any { it.itemId == id && it.fallback != null } -> Want.GEAR
        // Few sell one, so the offer has to stand until somebody does or goes and gets it.
        id in PkSpecialWeapons.missing(bot) -> Want.SUPPLY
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
        // A goal piece is wanted also while another piece is chosen for its slot, or it costs more than is free.
        if (record.want != Want.STOCK && BotSavingGoal.limit(bot, id) != null) return null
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
