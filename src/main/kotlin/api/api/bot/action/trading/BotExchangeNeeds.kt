package api.bot.action.trading

import io.luna.game.model.World
import io.luna.game.model.mob.bot.Bot
import java.util.WeakHashMap

/**
 * What bots need right now and nobody sells, so that it counts as demand although no offer stands for it. A bot that
 * waited with its coins in such an offer would get the goods too late.
 *
 * Each need counts for [MILLIS] or until its bot offers to buy the item. Nothing is saved.
 *
 * @author cbartram
 */
object BotExchangeNeeds {

    /** How long a need counts. */
    const val MILLIS = 30 * 60_000L

    private class Need(val amount: Int, val until: Long)

    private val worlds = WeakHashMap<World, HashMap<Int, HashMap<String, Need>>>()

    /** Notes that the bot is [amount] short of an item that it can't buy now. */
    fun note(bot: Bot, itemId: Int, amount: Int, now: Long = System.currentTimeMillis()) {
        if (amount < 1) return
        worlds.getOrPut(bot.world) { HashMap() }.getOrPut(itemId) { HashMap() }[bot.username] =
            Need(amount, now + MILLIS)
    }

    /** Forgets the need of a bot, which its offer now stands for. */
    fun met(bot: Bot, itemId: Int) {
        worlds[bot.world]?.get(itemId)?.remove(bot.username)
    }

    /** How many of an item others need, each of them for at most [most]. */
    fun units(bot: Bot, itemId: Int, most: Int = Int.MAX_VALUE, now: Long = System.currentTimeMillis()): Long {
        val needs = worlds[bot.world]?.get(itemId) ?: return 0
        needs.values.removeIf { it.until <= now }
        return needs.entries.sumOf { if (it.key == bot.username) 0L else minOf(it.value.amount, most).toLong() }
    }
}
