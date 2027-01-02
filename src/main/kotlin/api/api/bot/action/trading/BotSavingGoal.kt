package api.bot.action.trading

import api.attr.Attr
import api.attr.getValue
import api.attr.setValue
import api.bot.action.BotSupplySources
import api.bot.action.PkSpecialWeapons
import api.predef.ext.totalItemAmount
import engine.bot.gear.BotEquipmentPreferences
import engine.bot.gear.BotGearProgression
import engine.bot.gear.BotGearSelector
import io.luna.game.model.item.Equipment
import io.luna.game.model.mob.bot.Bot

/**
 * The one piece of gear that a bot saves for: a weapon, body or legs that it cannot pay for from its ordinary gear
 * budget. The goal is saved with the bot. While it is open, the bot may use all its coins for it except the reserve of
 * [BotCashBudget], and other gear and luxuries wait.
 *
 * The goal ends when the bot owns the piece, when the piece is no upgrade for the way the bot fights, or when it is no
 * longer for sale, or when the bot could pay for it for hours and still did not get it. It does not change otherwise.
 *
 * @author cbartram
 */
object BotSavingGoal {

    /**
     * A goal and the price the bot last saw it for.
     *
     * @author cbartram
     */
    data class Goal(val itemId: Int, val price: Long, val since: Long)

    /** How often a bot looks at its goal again. */
    const val REVIEW_MILLIS = 10 * 60_000L

    /** How soon a bot looks again while the route planner is at work. */
    private const val ROUTING_MILLIS = 1_000L

    /** How many reviews in a row may find nobody selling the piece before the goal ends. A shop restocks in between. */
    private const val UNSOLD_REVIEWS = 3

    /** After this many reviews with the coins at hand the bot gives the piece up, for it does not seem to get it. */
    private const val STUCK_REVIEWS = 36

    /** Dearer pieces than this and twenty times the coins of the bot are no goal. */
    private const val REACH_COINS = 300_000L
    private const val REACH_WEALTH = 20L

    /** The coins that a piece the bot can pay for at once still weighs, so that not only the price decides. */
    private const val EFFORT = 20_000.0

    /** A stopgap costs at most this part of the coins that are free for the goal, such as a fifth. */
    private const val STOPGAP_PART = 5L

    /** The share of the best piece that a stopgap has to add, so that its slot is empty or far below the bot. */
    private const val STOPGAP_GAIN = 0.5

    /** A smaller improvement than this is not saved for. */
    private const val MINIMUM_GAIN = 0.1

    /**
     * What the second weapon of a player killer is worth, compared with the gain of a better main weapon.
     */
    private const val SPECIAL_WEAPON_GAIN = 0.3

    /** While a goal is open, other gear is only bought when it costs no more than this or a fiftieth of the coins. */
    private const val SMALL_COINS = 1_000L

    private val slotWeights = mapOf(Equipment.WEAPON to 1.0, Equipment.CHEST to 0.6, Equipment.LEGS to 0.4)

    private var Bot.saved by Attr.string().persist("bot_saving_goal")
    private var Bot.nextReview by Attr.long()
    private var Bot.unsold by Attr.int()
    private var Bot.stuck by Attr.int()

    /** The piece that the bot buys while it saves for a dearer one, and the slots that it has done so for. */
    private var Bot.pending by Attr.nullableObj(Goal::class)
    private var Bot.stopgapSlots by Attr.string().persist("bot_saving_stopgaps")

    /** Saving is part of the Grand Exchange economy, so a bot that may not use the exchange chooses without a goal. */
    private fun saves(bot: Bot): Boolean = BotExchangeBook.open(bot) && !bot.preferences.isSkiller

    private fun stored(bot: Bot): Goal? {
        val fields = bot.saved.split(',')
        if (fields.size != 3) return null
        val id = fields[0].toIntOrNull()?.takeIf { it in 0..65535 } ?: return null
        val price = fields[1].toLongOrNull()?.takeIf { it > 0L } ?: return null
        return Goal(id, price, fields[2].toLongOrNull() ?: return null)
    }

    private fun store(bot: Bot, goal: Goal?) {
        bot.saved = goal?.let { "${it.itemId},${it.price},${it.since}" } ?: ""
    }

    /**
     * The open goal of the bot. Cheap and without side effects.
     */
    @JvmStatic
    fun current(bot: Bot): Goal? {
        if (!saves(bot)) return null
        return stored(bot)?.takeIf { bot.totalItemAmount(it.itemId) < 1 }
    }

    /**
     * The coins that the bot can put into its goal: all but the reserve, and what working supplies need first.
     */
    fun funds(bot: Bot): Long {
        val cash = BotGearDemand.equipmentCash(bot)
        val free = minOf(BotCashBudget.afterReserve(cash, 0L), cash - BotGearDemand.workingCoins(bot, cash))
        return free.coerceAtLeast(0L)
    }

    /**
     * If the bot has a goal that it cannot pay for yet, so that it has a reason to earn coins. Buy offers do not ask
     * this: supplies are offered for as without a goal, and what is left over goes to the goal.
     */
    @JvmStatic
    fun unaffordable(bot: Bot): Boolean = current(bot)?.let { it.price > funds(bot) } == true

    /**
     * How much the bot may spend on [itemId] because it is its goal piece or its stopgap, or 0 when it is neither.
     * Cheap and without side effects.
     */
    @JvmStatic
    fun spendingLimit(bot: Bot, itemId: Int): Long = limit(bot, itemId) ?: 0L

    /**
     * [spendingLimit], but `null` when the item is neither, so that a goal with no coins left still limits its price.
     * Prices of many items are asked, so the coins are only counted for these two.
     */
    internal fun limit(bot: Bot, itemId: Int): Long? {
        val goal = current(bot) ?: return null
        if (goal.itemId == itemId) return funds(bot)
        if (bot.pending?.itemId != itemId || stopgap(bot) == null) return null
        return funds(bot) / STOPGAP_PART
    }

    /**
     * A clearly better piece that the bot buys at once while it saves for its goal, since it wears next to nothing in
     * that slot. Once for each slot. Cheap and without side effects.
     */
    fun stopgap(bot: Bot): Goal? {
        val goal = current(bot) ?: return null
        return bot.pending?.takeIf { goal.price > funds(bot) && bot.totalItemAmount(it.itemId) < 1 }
    }

    /** Notes that the bot has got its stopgap, so that its slot gets no second one. */
    fun bought(bot: Bot) {
        val got = bot.pending?.takeIf { bot.totalItemAmount(it.itemId) > 0 } ?: return
        val slot = BotGearSelector.ALL_GEAR_IDS.value[got.itemId]?.index ?: return
        bot.stopgapSlots = (slots(bot) + slot).joinToString(",")
        bot.pending = null
    }

    private fun slots(bot: Bot): Set<Int> = bot.stopgapSlots.split(',').mapNotNullTo(HashSet()) { it.toIntOrNull() }

    private fun chooseStopgap(bot: Bot, goal: Goal, now: Long): Goal? {
        val funds = funds(bot)
        // While a route is unknown a better piece may be missing from the choice.
        if (goal.price <= funds || bot.actionHandler.shop.routing()) return null
        val share = funds / STOPGAP_PART
        val done = slots(bot)
        return BotEquipmentPreferences.upgrades(bot)
            .filter { it.gain >= STOPGAP_GAIN && it.item.index !in done && it.item.id != goal.itemId &&
                !BotGearProgression.paused(bot, it.item.id, now) }
            // The slot that matters most first, and in it the best piece that the share pays for.
            .sortedByDescending { slotWeights.getValue(it.item.index) * it.gain }
            // Only what a shop sells, since a stopgap is not worth a wait at the desks.
            .firstNotNullOfOrNull { upgrade ->
                BotSupplySources.routedQuote(bot, upgrade.item.id, 1)?.takeIf { it.maximumUnitPrice <= share }
                    ?.let { Goal(upgrade.item.id, it.totalCoins, now) }
            }?.takeUnless { bot.actionHandler.shop.routing() }
    }

    /**
     * If a piece of gear that costs [coins] has to wait for the goal. A weapon for a bot that has none does not.
     */
    fun delays(bot: Bot, itemId: Int, coins: Long): Boolean {
        val goal = current(bot) ?: return false
        if (goal.itemId == itemId) return false
        val need = BotGearDemand.forItem(bot, itemId)
        if (need != null && need.fallback == null && need.key.startsWith("gear:") &&
            need.key.endsWith(":${Equipment.WEAPON}")) return false
        return coins > maxOf(SMALL_COINS, BotGearDemand.equipmentCash(bot) / 50L)
    }

    /**
     * Ends a goal that is met or pointless, and sets one if the bot has none. It does its work once in
     * [REVIEW_MILLIS] and returns the open goal.
     */
    @JvmStatic
    @JvmOverloads
    fun review(bot: Bot, now: Long = System.currentTimeMillis()): Goal? {
        if (!saves(bot)) return null
        bought(bot)
        val goal = stored(bot)
        if (goal != null && bot.totalItemAmount(goal.itemId) > 0) {
            bot.log("Saving goal reached: item ${goal.itemId}.")
            store(bot, null)
        } else if (now < bot.nextReview) {
            return goal
        }
        bot.nextReview = now + REVIEW_MILLIS
        var open = stored(bot)
        if (open != null) open = keep(bot, open, now)
        if (open == null) open = choose(bot, now)
        bot.pending = open?.let { chooseStopgap(bot, it, now) }
        // The route planner answers within moments, so the bot looks again then.
        if (bot.actionHandler.shop.routing()) bot.nextReview = now + ROUTING_MILLIS
        return open
    }

    private fun keep(bot: Bot, goal: Goal, now: Long): Goal? {
        fun end(reason: String): Goal? {
            bot.log("Saving goal ended: item ${goal.itemId}, $reason.")
            store(bot, null)
            bot.unsold = 0
            bot.stuck = 0
            return null
        }
        if (BotEquipmentPreferences.upgrades(bot).none { it.item.id == goal.itemId } &&
            goal.itemId !in PkSpecialWeapons.missing(bot)) return end("no upgrade any more")
        val price = price(bot, goal.itemId)
        if (price == null) {
            if (bot.actionHandler.shop.routing()) return goal
            bot.unsold = bot.unsold + 1
            return if (bot.unsold < UNSOLD_REVIEWS) goal else end("nobody sells it")
        }
        bot.unsold = 0
        if (price > reach(bot)) return end("too dear at $price coins")
        bot.stuck = if (price <= funds(bot)) bot.stuck + 1 else 0
        if (bot.stuck >= STUCK_REVIEWS) {
            BotGearProgression.emptyVisit(bot, goal.itemId, "it was not got for hours", now)
            return end("not got")
        }
        return goal.copy(price = price).also { store(bot, it) }
    }

    private fun reach(bot: Bot): Long = maxOf(REACH_COINS, BotGearDemand.equipmentCash(bot) * REACH_WEALTH)

    /**
     * Takes the piece that helps most for what it costs. There is no goal if every piece that is for sale fits in the
     * ordinary gear budget, since the bot simply buys them. While one is dearer, the goal is the piece that helps most,
     * even one that the bot can pay for at once, so that it gets that first and then goes on to the dearer one.
     */
    private fun choose(bot: Bot, now: Long): Goal? {
        val upgrades = BotEquipmentPreferences.upgrades(bot).filter { it.gain >= MINIMUM_GAIN }
        val specials = PkSpecialWeapons.missing(bot)
        if (upgrades.isEmpty() && specials.isEmpty()) return null
        val funds = funds(bot)
        val reach = reach(bot)
        val allowance = BotGearDemand.equipmentAllowance(bot)
        var best: Goal? = null
        var bestValue = 0.0
        var dear = false
        // The strongest first, so that the price of a piece that cannot win is never asked.
        for (upgrade in upgrades.sortedByDescending { slotWeights.getValue(it.item.index) * it.gain }) {
            val worth = slotWeights.getValue(upgrade.item.index) * upgrade.gain
            // A piece that cannot win is only priced to learn if anything is out of the ordinary budget.
            if (dear && worth / EFFORT <= bestValue) break
            if (BotGearProgression.paused(bot, upgrade.item.id, now)) continue
            val price = price(bot, upgrade.item.id)?.takeIf { it <= reach } ?: continue
            if (price > allowance) dear = true
            val value = worth / (EFFORT + (price - funds).coerceAtLeast(0L))
            if (value > bestValue) {
                bestValue = value
                best = Goal(upgrade.item.id, price, now)
            }
        }
        // A player killer also saves for the second weapon of its build, which no upgrade of a slot would ask for.
        var second: Goal? = null
        for (special in specials) {
            if (BotGearProgression.paused(bot, special, now)) continue
            val price = price(bot, special)?.takeIf { it <= reach } ?: continue
            if (price > allowance) dear = true
            else if (second == null) second = Goal(special, price, now)
            val value = SPECIAL_WEAPON_GAIN / (EFFORT + (price - funds).coerceAtLeast(0L))
            if (value > bestValue) {
                bestValue = value
                best = Goal(special, price, now)
            }
        }
        // A better piece may be behind a seller whose route is not known yet.
        if (bot.actionHandler.shop.routing()) return null
        // Without a dearer piece to save for, the bot goes and buys its second weapon now.
        val goal = best?.takeIf { dear } ?: second ?: return null
        store(bot, goal)
        bot.log("Saving goal set: item ${goal.itemId} for ${goal.price} coins, $funds coins free.")
        return goal
    }

    /**
     * What the bot can get the piece for now: in a shop that it can reach, or on the Grand Exchange.
     */
    private fun price(bot: Bot, id: Int): Long? =
        BotSupplySources.routedQuote(bot, id, 1)?.totalCoins
            ?: BotExchangeBook.supply(bot, id, 1).firstOrNull()?.price?.toLong()
}
