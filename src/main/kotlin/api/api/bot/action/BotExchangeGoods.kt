package api.bot.action

import api.attr.Attr
import api.predef.*
import io.luna.game.model.mob.bot.Bot

/**
 * What a bot has taken out of its bank for the Grand Exchange and may still carry. It is saved with the bot, so that the
 * goods find their way back after a visit that was stopped, or cut short by a logout or a restart. Until they are back,
 * [game.bot.scripts.ExchangeReturnReflexScript] sends the bot to a bank before it goes on with anything else.
 *
 * After [MOST_FAILURES] tries that did not get them into a bank, they are forgotten and are like anything else that the
 * bot carries. Nothing is saved for a bot that has not taken anything out.
 *
 * @author cbartram
 */
object BotExchangeGoods {

    /** After how many failed tries to put the goods back they are forgotten. */
    const val MOST_FAILURES = 3

    private val goods = Attr.string().persist("bot_exchange_goods")
    private val failed = Attr.int().persist("bot_exchange_goods_failures")

    /** The ids that were taken out, notes included. */
    fun ids(bot: Bot): Set<Int> {
        val attributes = bot.attributes()
        if (!attributes.has(goods)) return emptySet()
        return attributes[goods].split(',').mapNotNullTo(HashSet()) { it.toIntOrNull() }
    }

    /** Remembers an item before it is taken out, as itself and as its note. */
    fun add(bot: Bot, id: Int) {
        val note = itemDef(id).notedId.orElse(id)
        bot.attributes()[goods] = (ids(bot) + id + note).joinToString(",")
    }

    /** How many tries to put the goods back have failed. */
    fun failures(bot: Bot): Int = if (bot.attributes().has(failed)) bot.attributes()[failed] else 0

    /** A try to put the goods back failed. */
    fun failedToPutBack(bot: Bot) {
        val count = failures(bot) + 1
        if (count < MOST_FAILURES) {
            bot.attributes()[failed] = count
            return
        }
        bot.log("Grand Exchange: the goods of a visit did not reach a bank, and are like any others from now on.")
        bot.attributes()[goods] = ""
        bot.attributes()[failed] = 0
    }

    /** If any of it is in the inventory. */
    fun carried(bot: Bot): Boolean {
        val ids = ids(bot)
        return ids.isNotEmpty() && bot.inventory.any { it != null && it.id in ids }
    }

    /** Forgets what was taken out once none of it is carried. */
    fun settle(bot: Bot) {
        if (!bot.attributes().has(goods) || carried(bot)) return
        bot.attributes()[goods] = ""
        if (bot.attributes().has(failed)) bot.attributes()[failed] = 0
    }

    /**
     * Puts what is carried of it into a bank, and nothing else.
     *
     * @return If none of it is carried now.
     */
    suspend fun putBack(bot: Bot, handler: BotActionHandler): Boolean {
        if (carried(bot) && handler.banking.travelToBankOpen()) {
            try {
                for (id in ids(bot)) {
                    if (bot.inventory.any { it != null && it.id == id }) handler.banking.depositAll(id)
                }
            } finally {
                bot.overlays.closeWindows()
            }
        }
        settle(bot)
        return !carried(bot)
    }
}
