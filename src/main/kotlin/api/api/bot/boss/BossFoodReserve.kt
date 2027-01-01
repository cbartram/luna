package api.bot.boss

import api.attr.Attr
import api.bot.action.food.BotFood
import api.bot.bank.BankFood
import api.bot.isRealBot
import api.predef.ext.totalItemAmount
import engine.bot.gear.BotGearPurpose
import game.player.item.consume.food.Food
import io.luna.game.model.mob.bot.Bot

/**
 * The food that a bot able to fight a boss keeps at home: enough healing for [TRIPS] group trips, in food of which
 * [BankFood.HEALING_SLOTS] pieces make a whole trip. It is held back from every sale, and a planner fills it up again
 * once less than [RESTOCK_TRIPS] trips are left.
 *
 * Whether a bot is able to is a search through its gear, so the answer is remembered for [LOOK_TICKS]. Sales ask for
 * the reserve on every offer.
 *
 * @author cbartram
 */
internal object BossFoodReserve {

    /**
     * How many boss trips of food a bot keeps.
     */
    const val TRIPS = 5

    /**
     * With less than this many trips left, a planner restocks after its next fight.
     */
    const val RESTOCK_TRIPS = 4

    /**
     * How long the answer to which boss a bot can fight counts: ten minutes.
     */
    private const val LOOK_TICKS = 1_000L

    /**
     * What a common piece of boss food heals, for turning missing healing into pieces to get.
     */
    private const val COMMON_HEAL = 12

    private val styles = listOf(BotGearPurpose.MELEE, BotGearPurpose.RANGED, BotGearPurpose.MAGIC)

    /**
     * What one trip takes.
     *
     * @property leastHeal The least one bite heals, so that the food slots of a trip hold enough.
     * @property healing The healing of one trip.
     */
    data class Need(val leastHeal: Int, val healing: Int)

    private class State {
        var need: Need? = null
        var lookAgain = Long.MIN_VALUE
    }

    private val state = Attr.obj { State() }

    /**
     * @return What a trip to the most demanding boss takes that the bot has the levels and the gear for, or `null` if
     * there is none.
     */
    fun need(bot: Bot): Need? {
        if (!bot.isRealBot()) return null
        val value = bot.attributes()[state.attr]
        val tick = bot.world.currentTick
        if (tick >= value.lookAgain) {
            value.lookAgain = tick + LOOK_TICKS
            value.need = BossTarget.entries.filter { able(bot, it) }.map { need(it) }.maxByOrNull { it.healing }
        }
        return value.need
    }

    /**
     * @return What one trip to [target] takes, in a group where bots form one.
     */
    fun need(target: BossTarget): Need {
        val budget = BossFood.policy(target, true)
        val perSlot = (budget.requiredHealing + BankFood.HEALING_SLOTS - 1) / BankFood.HEALING_SLOTS
        return Need(maxOf(budget.minimumBiteHealing, perSlot), budget.requiredHealing)
    }

    private fun able(bot: Bot, target: BossTarget): Boolean =
        styles.any { BossReadiness.loadout(bot, target, target.groupReadiness != null, it) != null }

    /**
     * @return The healing of everything the bot owns that counts for the trips of [need].
     */
    private fun healing(bot: Bot, need: Need): Long =
        ids(need).sumOf { bot.totalItemAmount(it).toLong() * healing(it) }

    private fun healing(id: Int): Int = Food.ID_TO_FOOD.getValue(id).heal * BotFood.bites(id)

    private fun ids(need: Need): List<Int> = byHeal.getValue(need.leastHeal)

    /**
     * The food that counts from each least heal on, the best first.
     */
    private val byHeal: Map<Int, List<Int>> by lazy {
        BossTarget.entries.map { need(it).leastHeal }.distinct().associateWith { least ->
            Food.ID_TO_FOOD.filterValues { it.heal >= least }.keys.sortedByDescending { healing(it) }
        }
    }

    /**
     * @return How many whole trips the bot's food lasts, or `null` if it can fight no boss.
     */
    fun trips(bot: Bot): Int? = need(bot)?.let { (healing(bot, it) / it.healing).toInt() }

    /**
     * @return Whether the bot can fight a boss and is running out of the food for it.
     */
    fun runningOut(bot: Bot): Boolean = trips(bot).let { it != null && it < RESTOCK_TRIPS }

    /**
     * @return The pieces of common boss food that are missing from a full reserve.
     */
    fun missing(bot: Bot): Int {
        val need = need(bot) ?: return 0
        val healing = (TRIPS.toLong() * need.healing - healing(bot, need)).coerceAtLeast(0L)
        val each = maxOf(COMMON_HEAL, need.leastHeal)
        return ((healing + each - 1) / each).toInt()
    }

    /**
     * @return The pieces of every food that belong to the reserve, taken from the best food down.
     */
    fun retained(bot: Bot): Map<Int, Int> {
        val need = need(bot) ?: return emptyMap()
        var open = TRIPS.toLong() * need.healing
        return buildMap {
            for (id in ids(need)) {
                if (open <= 0L) break
                val each = healing(id)
                val held = minOf(bot.totalItemAmount(id).toLong(), (open + each - 1) / each).toInt()
                if (held > 0) put(id, held)
                open -= held.toLong() * each
            }
        }
    }

    /**
     * @return Whether one more [id] would go into the reserve.
     */
    fun wants(bot: Bot, id: Int): Boolean {
        val need = need(bot) ?: return false
        return id in ids(need) && healing(bot, need) < TRIPS.toLong() * need.healing
    }

    /**
     * @param offered What the bot has put into a trade already, which it no longer counts as owned.
     * @return Whether the trade leaves the reserve as full as it was, or full.
     */
    fun allows(bot: Bot, offered: Map<Int, Int>): Boolean {
        val need = need(bot) ?: return true
        val given = offered.entries.sumOf { (id, amount) -> if (id in ids(need)) amount.toLong() * healing(id) else 0L }
        if (given <= 0L) return true
        return healing(bot, need) >= TRIPS.toLong() * need.healing
    }

    /**
     * @return The most of [id] the bot can sell without touching the reserve.
     */
    fun saleable(bot: Bot, id: Int, offered: Map<Int, Int> = emptyMap()): Long {
        val need = need(bot) ?: return Long.MAX_VALUE
        if (id !in ids(need)) return Long.MAX_VALUE
        val given = offered.entries.sumOf { (food, amount) ->
            if (food in ids(need)) amount.toLong() * healing(food) else 0L }
        return ((healing(bot, need) + given - TRIPS.toLong() * need.healing) / healing(id)).coerceAtLeast(0L)
    }
}
