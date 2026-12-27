package api.bot.action

import api.bot.isRealBot
import api.predef.*
import api.predef.ext.*
import engine.exchange.ExchangeDesk
import engine.exchange.ExchangeOffer
import game.player.item.consume.food.Food
import io.luna.game.model.World
import io.luna.game.model.def.WantedItemDefinition
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.mob.bot.Bot
import java.lang.ref.WeakReference

/**
 * What a bot has on the Grand Exchange. There are three amounts of an item, and each has its own name:
 *
 * * What the bot **has**, in its inventory, bank and equipment: `totalItemAmount`.
 * * What is **on its way** to it, [incomingAmount]: what has been bought or given back and waits to be collected. It
 *   only lowers what the bot still goes to buy for a lasting want, see [lower].
 * * What its offers **hold** or have waiting, [heldAmount]. It counts in the wealth of the bot, beside its coins.
 *
 * The last two are never part of the first, so a want stays until the items have arrived.
 *
 * What an open buy offer still asks for is none of these. It is only a hope that somebody sells, so the bot goes on to
 * buy it where it can. If it gets it elsewhere, the want is gone and [api.bot.action.trading.BotExchangeBuying] ends
 * the offer.
 *
 * Only real bots with a save trade on the exchange. The amounts count for as long as there are offers, also while the
 * exchange takes no new ones. A bot without offers is not changed by any of this.
 *
 * @author cbartram
 */
object BotExchangeStock {

    private var checked = WeakReference<World>(null)
    private var screens = false

    /** If this bot may use the exchange now: it is a bot with a save, the setting is on and the cache has the screens. */
    fun usable(bot: Bot): Boolean {
        if (!trades(bot)) return false
        val world = bot.world ?: return false
        if (world.exchange?.isEnabled != true) return false
        // Looking the screens up goes through every widget, so it is done once.
        if (checked.get() !== world) {
            screens = ExchangeDesk.isAvailable(bot)
            checked = WeakReference(world)
        }
        return screens
    }

    private fun trades(bot: Bot): Boolean = bot.isRealBot() && !bot.isTemporary && !bot.isEventBot

    /** The offers of this bot. Bots read only their own offers here. */
    fun offers(bot: Bot): List<ExchangeOffer> {
        val exchange = bot.world?.exchange ?: return emptyList()
        if (!trades(bot)) return emptyList()
        // A bot has a name from the start. One without is a stand in, and has no offers either.
        val name: String? = bot.username
        return if (name == null) emptyList() else exchange.offersOf(name)
    }

    /**
     * How many of an item are on their way to the bot. A bank note counts as its item. While the exchange takes no new
     * offers, a bot collects nothing, so nothing is on its way.
     */
    fun incoming(bot: Bot, id: Int): Long {
        val offers = offers(bot)
        if (offers.isEmpty() || bot.world.exchange?.isEnabled != true) return 0
        val item = unnoted(id)
        return offers.sumOf { if (it.itemId == item) it.readyItems.toLong() else 0L }
    }

    /** How many of an item are in the offers of the bot or wait there to be collected. */
    fun held(bot: Bot, id: Int): Long {
        val offers = offers(bot)
        if (offers.isEmpty()) return 0
        val item = unnoted(id)
        return offers.sumOf { if (it.itemId == item) it.heldItems.toLong() + it.readyItems else 0L }
    }

    /**
     * What is left of [amount] after what is on its way. A lasting want or a saved target passes here once, when it is
     * turned into something to go and buy. Lowering it twice would leave the bot short. The want itself stays as it is,
     * and what an activity needs right now does not pass here at all.
     *
     * Food is never lowered while the bot has none of it.
     */
    fun lower(bot: Bot, id: Int, amount: Int): Int {
        val coming = incoming(bot, id)
        if (coming <= 0) return amount
        if (unnoted(id) in Food.ID_TO_FOOD && bot.totalItemAmount(id) == 0) return amount
        return (amount - coming).coerceAtLeast(0).toInt()
    }

    /** A demand with its target lowered by what is on its way, or `null` if nothing is left to buy. */
    fun lower(bot: Bot, wanted: WantedItemDefinition): WantedItemDefinition? {
        val target = lower(bot, wanted.id, wanted.target)
        if (target == wanted.target) return wanted
        if (target <= bot.totalItemAmount(wanted.id)) return null
        return WantedItemDefinition(wanted.id, minOf(wanted.min, target), target, wanted.skill, wanted.maxLevel,
            wanted.priority, wanted.tags)
    }

    private fun unnoted(id: Int): Int =
        ItemDefinition.ALL.get(id).map { it.unnotedId.orElse(id) }.orElse(id)
}

/** How many of an item are on their way to this bot from the Grand Exchange, see [BotExchangeStock]. */
fun Bot.incomingAmount(id: Int): Long = BotExchangeStock.incoming(this, id)

/** How many of an item the Grand Exchange offers of this bot hold, see [BotExchangeStock]. */
fun Bot.heldAmount(id: Int): Long = BotExchangeStock.held(this, id)
