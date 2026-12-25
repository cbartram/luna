package api.bot.action.trading

import api.attr.Attr
import api.bot.action.BotExchangeStock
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
import io.luna.game.model.mob.bot.Bot
import kotlin.math.floor
import kotlin.math.roundToLong

/**
 * Decides what a bot offers to buy on the Grand Exchange, for how much, and which of its buy offers it ends.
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
 * * A shop that the bot can reach and that sells all of it for no more than the bot would offer wins. So does a shop,
 *   or making it, when that costs less than any bot asks for it.
 * * A bot can not see what others offer. It learns that nobody sells an item when its own offer got nothing within
 *   [UNFILLED_MILLIS]. It then ends the offer and leaves the item alone for [GIVEN_UP_MILLIS]. An offer for a saved
 *   target stays as a sign of demand if nobody has traded the item lately either, in at most [QUIET_SLOTS] slots.
 * * A bot wants many pieces of equipment that nobody sells. Those that nobody has traded lately take at most
 *   [QUIET_SLOTS] slots, so that the other slots and coins are left for supplies.
 * * At most the part `exchange.bot_buy_share` of the coins of a bot are in its buy offers. The reserve of
 *   [BotCashBudget] and [KEPT_COINS] coins never go into one. Nothing goes into offers if the bot would then lack
 *   coins for its weapon or its Ranged kit, see [budget].
 *
 * The wants of the offers are saved with the bot, so that it ends only offers that it placed for them.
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
        SUPPLY("its combat or collection supplies")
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

    /** A buy offer that a bot means to end, and whether it leaves the item alone for a while after that. */
    data class Ending(val offerId: Long, val itemId: Int, val why: String, val givesUp: Boolean)

    /** The want of one buy offer, as it is saved. */
    private data class Record(val itemId: Int, val quantity: Int, val price: Int, val want: Want, val target: Int,
                              val key: String) {
        fun isFor(offer: ExchangeOffer): Boolean = offer.type == OfferType.BUY && offer.itemId == itemId &&
            offer.quantity == quantity && offer.price == price
    }

    /** The coins of a bot that never go into offers, which pay its food, tolls and boats. */
    const val KEPT_COINS = 1_000L

    /** How many offers of a bot can stay although nobody sells their items, as a sign of demand. */
    const val QUIET_SLOTS = 2

    /** After how long an offer that nothing was sold to is ended. */
    const val UNFILLED_MILLIS = 60 * 60_000L

    /** How long a bot does not offer for an item that it gave up on. */
    const val GIVEN_UP_MILLIS = 2 * 60 * 60_000L

    /** How long a trade of an item counts as lately. */
    private const val TRADED_MILLIS = 7 * 24 * 60 * 60_000L

    private const val COINS = 995
    private const val MOST_REMEMBERED = 32

    private val records = Attr.string().persist("bot_exchange_wants")
    private val givenUp = Attr.string().persist("bot_exchange_gave_up")

    /**
     * The offers that the bot can place now, the most urgent want first, at most [most] and none of the items [except].
     * Their price together fits into the coins that the bot can put into offers.
     */
    fun bids(bot: Bot, most: Int, except: Set<Int> = emptySet(), now: Long = System.currentTimeMillis(),
             share: Double = Luna.settings().exchange().botBuyShare(),
             minimum: Int = Luna.settings().exchange().botMinOffer()): List<Bid> {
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
        for (wanted in wants(bot, now)) {
            if (bids.size >= most || coins < minimum) break
            val id = ItemDefinition.ALL.get(wanted.id).map { it.unnotedId.orElse(wanted.id) }.orElse(wanted.id)
            if (id == COINS || id in except || !ItemExchangeDefinition.canTrade(id) ||
                standing.any { it.itemId == id }) continue
            val want = kindOf(bot, id, now)
            if (want.shortLived && wanted.priority == WantedItemPriority.URGENT) {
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
            val bid = biddingPrice(bot, id, guide, making = making)
            if (bid < 1) continue
            val limit = bot.world.exchange?.leftToBuy(bot.username, id) ?: Int.MAX_VALUE
            val wantedNow = minOf(missing, limit)
            if (wantedNow < 1) continue
            val shop = BotSupplySources.reachableQuote(bot, id, 1)?.maximumUnitPrice
            if (shop != null && shop <= bid) {
                val all = BotSupplySources.reachableQuote(bot, id, wantedNow)
                if (all != null && all.quantity >= wantedNow && all.maximumUnitPrice <= bid) {
                    bot.log("Grand Exchange: not offering for ${name(id)}, a shop sells all $wantedNow for " +
                        "${all.maximumUnitPrice} coins or less, and it would offer $bid.")
                    continue
                }
            }
            val price = biddingPrice(bot, id, guide, shop, making)
            // What bots ask is at least this, so a lower offer would find no seller.
            val leastAsked = (guide * (100 - BotExchangeSelling.PRICE_SPREAD) / 100.0).roundToLong()
            if (price < leastAsked) {
                bot.log("Grand Exchange: not offering for ${name(id)}, a shop or making it costs $price, and no bot " +
                    "asks so little.")
                continue
            }
            val quantity = minOf(wantedNow.toLong(), coins / price).toInt()
            if (quantity < 1 || quantity.toLong() * price < minimum) continue
            bids += Bid(id, quantity, price, want, key, target, owned, guide, shop, making)
            coins -= quantity.toLong() * price
            taken += key
            if (quietGear) untraded++
        }
        return bids
    }

    /**
     * What a bot offers for one of an item: the guide price, a little different from bot to bot, and never more than a
     * shop that it can reach asks or than it costs the bot to make. Nothing of the order book is read.
     */
    fun biddingPrice(bot: Bot, itemId: Int, guide: Long = bot.world.economy.peekPrice(itemId), shop: Long? = null,
                     making: Long? = null): Int {
        if (guide < 1) return 0
        val percent = BotExchangeSelling.priceOffset(bot, itemId)
        val near = (guide * (100 + percent) / 100.0).roundToLong()
        return minOf(near, shop ?: Long.MAX_VALUE, making ?: Long.MAX_VALUE).coerceIn(1L, Int.MAX_VALUE.toLong())
            .toInt()
    }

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
        val short = free > 0 && (BotGearDemand.needsFunding(bot, free) || RangedTrainingPlan.needsFunding(bot, free))
        return if (short) 0L else free
    }

    /**
     * The bid as it can be placed now, at the desks: for no more than the bot still misses and can still pay, or `null`
     * if its want is gone, has an offer by now or is too small to offer for.
     */
    fun stillWanted(bot: Bot, bid: Bid, now: Long = System.currentTimeMillis(),
                    minimum: Int = Luna.settings().exchange().botMinOffer()): Bid? {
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
        val quantity = minOf(bid.quantity.toLong(), (target - owned).toLong(), budget(bot) / bid.price).toInt()
        val fitting = bid.copy(quantity = quantity, target = target, owned = owned)
        return fitting.takeIf { quantity > 0 && it.worth >= minimum }
    }

    /**
     * The open buy offers of the bot that it ends at its next visit. A bot that is [short] of coins ends all that hold
     * some. Only offers that were placed for a want are looked at.
     */
    fun endings(bot: Bot, short: Boolean, now: Long = System.currentTimeMillis()): List<Ending> {
        val saved = records(bot)
        if (saved.isEmpty()) return emptyList()
        val time = bot.world.exchange?.now() ?: return emptyList()
        val poor = short || coins(bot) < KEPT_COINS
        // The offers that stay as a sign of demand so far, the oldest first.
        var staying = 0
        return BotExchangeStock.offers(bot).filter { it.type == OfferType.BUY && it.state == OfferState.OPEN }
            .sortedBy { it.id }.mapNotNull { offer ->
                val record = saved.firstOrNull { it.isFor(offer) } ?: return@mapNotNull null
                if (poor && offer.heldCoins > 0) {
                    val why = if (short) "it is short of coins" else "it has less than $KEPT_COINS coins"
                    return@mapNotNull Ending(offer.id, offer.itemId, why, true)
                }
                val gone = gone(bot, record, now)
                if (gone != null) {
                    return@mapNotNull Ending(offer.id, offer.itemId, gone, record.want == Want.GEAR)
                }
                if (offer.filled > 0 || time - offer.placedAt < UNFILLED_MILLIS) return@mapNotNull null
                when {
                    record.want != Want.SAVED -> Ending(offer.id, offer.itemId, "nobody has sold it any", true)
                    traded(bot, offer.itemId, now) || ++staying <= QUIET_SLOTS -> null
                    else -> Ending(offer.id, offer.itemId, "nobody sells it, and $QUIET_SLOTS such offers are enough",
                        true)
                }
            }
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
    fun giveUp(bot: Bot, itemId: Int, now: Long = System.currentTimeMillis()) {
        val entries = givenUpItems(bot, now).toMutableMap()
        entries[itemId] = now
        bot.attributes()[givenUp] = entries.entries.sortedByDescending { it.value }.take(MOST_REMEMBERED)
            .joinToString(",") { "${it.key}:${it.value}" }
    }

    /** If the bot gave up on an item a while ago. */
    fun gaveUp(bot: Bot, itemId: Int, now: Long = System.currentTimeMillis()): Boolean =
        itemId in givenUpItems(bot, now)

    /** If anybody has bought or sold an item lately, as the guide price tells. */
    fun traded(bot: Bot, itemId: Int, now: Long = System.currentTimeMillis()): Boolean {
        val data = bot.world.economy.prices?.get(itemId) ?: return false
        return data.samples > 0 && now - data.lastUpdated < TRADED_MILLIS
    }

    /** What the bot goes shopping for, the most urgent first. */
    private fun wants(bot: Bot, now: Long): List<WantedItemDefinition> {
        val result = LinkedHashMap<Int, WantedItemDefinition>()
        for (wanted in BotTradeIntentions.purchases(bot, now)) result[wanted.id] = wanted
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

    private fun givenUpItems(bot: Bot, now: Long): Map<Int, Long> {
        val attributes = bot.attributes()
        if (!attributes.has(givenUp)) return emptyMap()
        return attributes[givenUp].split(',').mapNotNull { entry ->
            val id = entry.substringBefore(':').toIntOrNull()
            val time = entry.substringAfter(':').toLongOrNull()
            if (id == null || time == null || now - time >= GIVEN_UP_MILLIS) null else id to time
        }.toMap()
    }

    private fun name(itemId: Int): String = itemDef(itemId).name
}
