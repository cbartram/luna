package api.bot.action.trading

import api.attr.Attr
import api.bot.isRealBot
import api.predef.*
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.bot.Bot

/**
 * What a bot does not offer on the Grand Exchange although it could sell it by hand. An offer takes goods away for as long
 * as it stands, so this holds back what the bot is likely to want again:
 *
 * * what it wants for now ([io.luna.game.model.mob.bot.brain.BotPreference.getTemporaryWantedItems]),
 * * what an activity wanted until a moment ago, and the materials in between of a production plan,
 * * what it has bought itself in the last hours, and
 * * empty containers that it fills, since plans and jobs name only the full one.
 *
 * It only counts for the exchange. Trades by hand and shop sales do not ask here. Nothing is remembered while the exchange
 * is closed.
 *
 * @author cbartram
 */
object BotExchangeKeep {

    /** Everything of an item is held back. */
    const val ALL = Int.MAX_VALUE

    /** The empty vial and the empty bucket, which bots also fill as a job of its own. */
    private val ALWAYS = listOf(229, 1925)

    /** The empty container of each other full one whose filling is no production recipe. */
    private val CONTAINERS = mapOf(1937 to 1935)

    /** How long after a purchase the item is held back. */
    private const val BOUGHT_MILLIS = 4 * 60 * 60_000L

    /** How long after the end of a want the item is held back. */
    private const val LAPSED_MILLIS = 60 * 60_000L

    private const val MOST_REMEMBERED = 64

    private val purchases = Attr.string().persist("bot_exchange_bought")

    /** How many of each item the bot keeps, by id. */
    fun reserve(bot: Bot, now: Long = System.currentTimeMillis(), bought: Int = -1): Map<Int, Int> {
        val reserve = HashMap<Int, Int>()
        fun keep(id: Int, amount: Int) = reserve.merge(id, amount, ::maxOf)
        for (wanted in bot.preferences.temporaryWantedItems) keep(wanted.id, wanted.target)
        for (id in BotTradeIntentions.lapsedWants(bot, now - LAPSED_MILLIS)) keep(id, ALL)
        for (id in BotTradeIntentions.productionGoods(bot)) keep(id, ALL)
        // What was bought to be sold on is not held back for having been bought.
        for (id in recentlyBought(bot, now)) if (id != bought) keep(id, ALL)
        for (id in ALWAYS) keep(id, ALL)
        val needed = BotTradeIntentions.supplyDemandIds(bot, now)
        for ((full, empty) in CONTAINERS) if (full in needed || full in reserve) keep(empty, ALL)
        return reserve
    }

    /** Remembers that a bot has bought an item, in a shop or from another player. */
    @JvmStatic
    fun bought(player: Player, id: Int, now: Long = System.currentTimeMillis()) {
        val bot = player as? Bot ?: return
        // What a merchant buys is its stock, which it sells on.
        if (!bot.isRealBot() || bot.world?.exchange?.isEnabled != true || id == 995 ||
            bot.preferences.isMerchant) return
        val base = itemDef(id).unnotedId.orElse(id)
        val entries = entries(bot).filterValues { now - it < BOUGHT_MILLIS }.toMutableMap()
        entries[base] = now
        bot.attributes()[purchases] = entries.entries.sortedByDescending { it.value }.take(MOST_REMEMBERED)
            .joinToString(",") { "${it.key}:${it.value}" }
        bot.log("Bought ${itemDef(base).name}, so it keeps it off the Grand Exchange for a while.")
    }

    /** Forgets that a bot has bought an item, which it did to sell it on. */
    fun sellOn(bot: Bot, id: Int) {
        bot.attributes()[purchases] = entries(bot).filterKeys { it != id }.entries
            .joinToString(",") { "${it.key}:${it.value}" }
    }

    /** Remembers what a bot got in a trade by hand. */
    @JvmStatic
    fun received(player: Player, items: Iterable<Item?>) {
        for (item in items) if (item != null) bought(player, item.id)
    }

    fun recentlyBought(bot: Bot, now: Long = System.currentTimeMillis()): Set<Int> =
        entries(bot).filterValues { now - it < BOUGHT_MILLIS }.keys

    private fun entries(bot: Bot): Map<Int, Long> {
        val attributes = bot.attributes()
        if (!attributes.has(purchases)) return emptyMap()
        return attributes[purchases].split(',').mapNotNull { entry ->
            val id = entry.substringBefore(':').toIntOrNull()
            val time = entry.substringAfter(':').toLongOrNull()
            if (id == null || time == null) null else id to time
        }.toMap()
    }
}
