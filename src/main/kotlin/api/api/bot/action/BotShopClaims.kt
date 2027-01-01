package api.bot.action

import io.luna.game.model.mob.bot.Bot
import java.util.WeakHashMap

/**
 * Remembers which shop stock bots are on their way to buy, so that no bot walks to a shop for pieces that others will
 * have bought before it arrives. A claim lives in memory only, and ends with the errand or after [CLAIM_TIME].
 *
 * @author cbartram
 */
internal object BotShopClaims {

    /** A trip to a shop is over by then. */
    private val CLAIM_TIME = SUPPLY_TRIP_TIMEOUT

    private class Claim(val quantity: Int, val until: Long)

    private val claims = HashMap<Int, WeakHashMap<Bot, Claim>>()

    /** How many of [id] other bots are on their way to buy. */
    fun claimed(bot: Bot, id: Int, now: Long = System.currentTimeMillis()): Int {
        val open = claims[id] ?: return 0
        open.values.removeIf { it.until <= now }
        return open.entries.sumOf { (other, claim) ->
            if (other !== bot && other.world === bot.world) claim.quantity else 0
        }
    }

    fun claim(bot: Bot, id: Int, quantity: Int, now: Long = System.currentTimeMillis()) {
        claims.getOrPut(id) { WeakHashMap() }[bot] = Claim(quantity, now + CLAIM_TIME.inWholeMilliseconds)
    }

    fun release(bot: Bot, id: Int) {
        claims[id]?.remove(bot)
    }

    /**
     * The quote for [quantity] of [id] from what is left in the shops that the bot has a route to once the others have
     * had theirs, at the prices that the stock will have then. Returns `null` if they leave none.
     */
    fun quote(bot: Bot, id: Int, quantity: Int): BotSupplySources.Quote? {
        val others = claimed(bot, id)
        if (others == 0) return BotSupplySources.routedQuote(bot, id, quantity)
        val all = BotSupplySources.routedQuote(bot, id, others + quantity) ?: return null
        val theirs = BotSupplySources.routedQuote(bot, id, others) ?: return null
        val left = all.quantity - theirs.quantity
        if (left < 1) return null
        return BotSupplySources.Quote(left, all.maximumUnitPrice, all.totalCoins - theirs.totalCoins)
    }
}
