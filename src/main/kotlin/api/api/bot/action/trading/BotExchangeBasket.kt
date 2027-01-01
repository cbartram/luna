package api.bot.action.trading

import api.bot.script.ProfitGatheringGoal
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import game.bot.scripts.trading.NativeProductionSaleScript
import io.luna.game.model.EntityState
import io.luna.game.model.World
import io.luna.game.model.mob.bot.Bot
import java.util.UUID
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/**
 * What one outing brings for open buy offers, when it can bring more than one item: each item is held for the bot from
 * the choice of the outing, and what the bot gained of it is taken to the desks at the end.
 *
 * @author cbartram
 */
internal class BotExchangeBasket(val parts: List<Part>, val deadline: Long) {

    /**
     * The share of the bot in the offers for one item.
     *
     * @param least The least that the bot takes for one.
     * @param opening How many the bot owned when it chose the outing.
     */
    data class Part(val identity: String, val itemId: Int, val quantity: Int, val least: Long, val opening: Long)

    private var kept = false
    private var settled = false

    /** If the time of the outing is over, which a long logout can see to while its script still has time left. */
    fun over(now: Long = System.currentTimeMillis()): Boolean = now >= deadline

    /** Takes the parts again after the script was restored. */
    fun keep(bot: Bot) {
        if (kept || settled) return
        kept = true
        for (part in parts) {
            NativeOutputDemand.track(bot, part.identity, mapOf(part.itemId to part.quantity.toLong()), deadline,
                mapOf(part.itemId to part.least))
            active[part.identity] = Worker(bot.world, bot.username, part.itemId, deadline)
        }
    }

    private fun gained(bot: Bot, part: Part): Int = minOf(part.quantity.toLong(),
        ProfitGatheringGoal.physical(bot, part.itemId) - part.opening).coerceAtLeast(0L).toInt()

    /** If the bot has everything that it set out for. */
    fun reached(bot: Bot): Boolean = parts.all { gained(bot, it) >= it.quantity }

    /**
     * Takes what was gained to the desks and gives up the rest. A bot that leaves gives up all of it. It only does this
     * once.
     *
     * @param forThem Whether the outing only got the goods for the offers. A bot keeps what it wants for itself of
     * what it did not get that way.
     */
    fun sell(bot: Bot, staying: Boolean = bot.state == EntityState.ACTIVE, forThem: Boolean = true) {
        if (settled) return
        settled = true
        val now = System.currentTimeMillis()
        for (part in parts) {
            active.remove(part.identity)
            val amount = if (staying) gained(bot, part) else 0
            val sale = if (amount < 1) null else NativeProductionSaleScript.createForOutput(bot, part.identity,
                // Got for the offers, as bought goods are, so the bot does not hold it back for itself.
                part.itemId, amount, part.least, now + SALE_TIME.inWholeMilliseconds, bought = forThem)
            if (sale != null) {
                bot.scriptStack.softPushHead(sale)
            } else {
                NativeOutputDemand.release(part.identity)
                BotExchangeOrders.gaveUp(bot, part.itemId, BotExchangeOrders.NOT_DONE)
            }
        }
    }

    fun save(): JsonObject = JsonObject().also { data ->
        data.addProperty("deadline", deadline)
        data.addProperty("settled", settled)
        data.add("parts", JsonArray().also { array ->
            for (part in parts) array.add(JsonObject().also {
                it.addProperty("identity", part.identity)
                it.addProperty("item", part.itemId)
                it.addProperty("quantity", part.quantity)
                it.addProperty("least", part.least)
                it.addProperty("opening", part.opening)
            })
        })
    }

    companion object {
        private val SALE_TIME = 10.minutes

        private data class Worker(val world: World, val owner: String, val itemId: Int, val until: Long)

        private val active = HashMap<String, Worker>()

        /** How many bots are out for any of these items in this way. */
        fun workers(world: World, items: Set<Int>, now: Long = System.currentTimeMillis()): Int {
            active.values.removeIf { it.until <= now }
            return active.values.filter { it.world === world && it.itemId in items }.distinctBy { it.owner }.size
        }

        /**
         * Takes on a share of the offers for each item of [wanted], in its order, while the bot has a slot to sell in.
         *
         * @param wanted How many of each item the outing can bring.
         * @return The basket, or `null` if no offer was left for the bot.
         */
        fun take(bot: Bot, wanted: Map<Int, Int>, duration: Duration): BotExchangeBasket? {
            val deadline = System.currentTimeMillis() + duration.inWholeMilliseconds
            val parts = ArrayList<Part>()
            for ((id, quantity) in wanted) {
                if (quantity < 1 || !BotExchangeOrders.hasSlot(bot)) continue
                val identity = UUID.randomUUID().toString()
                NativeOutputDemand.mark(bot, identity, id, quantity.toLong(), deadline,
                    NativeOutputDemand.floor(bot, id))
                val order = BotExchangeOrders.work(bot, id) ?: continue
                parts += Part(identity, id, order.amount, order.price.toLong(),
                    ProfitGatheringGoal.physical(bot, id))
            }
            return if (parts.isEmpty()) null else BotExchangeBasket(parts, deadline).also { it.keep(bot) }
        }

        fun load(data: JsonObject): BotExchangeBasket = BotExchangeBasket(data.getAsJsonArray("parts").map {
            val part = it.asJsonObject
            Part(part.get("identity").asString, part.get("item").asInt, part.get("quantity").asInt,
                part.get("least").asLong, part.get("opening").asLong)
        }, data.get("deadline").asLong).also { it.settled = data.get("settled")?.asBoolean ?: false }
    }
}
