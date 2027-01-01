package api.bot.action.eating

import api.bot.action.PkFightSkill
import api.bot.action.PkSkillTuning
import io.luna.game.model.mob.bot.brain.BotPkSkill.Area
import api.bot.Suspendable.waitFor
import api.bot.action.trading.BotTradeIntentions
import api.predef.*
import api.predef.ext.canUseWantedItem
import game.player.item.consume.food.Food
import game.player.item.consume.food.Food.Companion.canEat
import io.luna.game.model.item.Item
import io.luna.game.model.mob.bot.Bot
import kotlin.time.Duration.Companion.seconds

/**
 * Combo eating: a skilled bot that is really low clicks its food and a cooked karambwan in the same tick.
 *
 * A skilled bot is dextrous and not dumb. In a fight against a player its hidden skill counts instead. The karambwan costs it more attack time on top of the food, so it is only
 * added while both heal in full and the bot is in the lower part of its hitpoints. Skilled bots also pack a few for
 * boss trips and player fights, from their bank or the market.
 *
 * @author cbartram
 */
object ComboEating {

    /**
     * The share of its hitpoints at or below which a skilled bot adds a karambwan.
     */
    const val LOW_HEALTH_PERCENT = 45

    /**
     * How many karambwans a skilled bot packs.
     */
    const val PACKED = 3

    /**
     * How many karambwans a skilled bot that runs short wants to own.
     */
    private const val STOCK = 10

    /**
     * The slots a bot keeps free after packing karambwans beyond its food budget, for loot.
     */
    private const val SPARE_SLOTS = 5

    fun skilled(bot: Bot): Boolean = bot.personality.isDextrous && !bot.personality.isDumb

    /**
     * Whether the bot eats two kinds of food at once in a fight against a player.
     */
    fun skilledAgainstPlayers(bot: Bot): Boolean = PkSkillTuning.comboEats(PkFightSkill.of(bot).level(Area.EATING))

    /**
     * What a bot picks its next food from: a skilled one saves its karambwans for a combo while it has other food.
     */
    fun choices(bot: Bot, foods: List<CarriedFood>, skilled: Boolean = skilled(bot)): List<CarriedFood> =
        if (!skilled) foods else foods.filter { it.food != Food.KARAMBWAN }.ifEmpty { foods }

    /**
     * Whether a karambwan right after [first] would be used in full by a bot at [health].
     */
    fun worthIt(bot: Bot, first: Food, health: Int): Boolean {
        val maximum = bot.totalHealth
        return first != Food.KARAMBWAN && first.heal > 0 && health * 100 <= maximum * LOW_HEALTH_PERCENT &&
            maximum - health >= first.heal + Food.KARAMBWAN.heal
    }

    /**
     * Eats [food], with a karambwan in the same tick when that helps a skilled bot that carries one.
     *
     * @param health The hitpoints the bot believes it has.
     * @param skilled Whether the bot knows how to do that.
     * @return `true` if the bot ate [food].
     */
    suspend fun eat(bot: Bot, food: CarriedFood, health: Int, skilled: Boolean = skilled(bot)): Boolean {
        val inventory = bot.actionHandler.inventory
        val karambwan = if (skilled && worthIt(bot, food.food, health) && bot.canEat(food.food) &&
            bot.canEat(Food.KARAMBWAN)) bot.inventory.computeIndexForId(Food.KARAMBWAN.id) else -1
        if (karambwan < 0) return inventory.eat(food.index, food.id)
        bot.log("Eating ${food.food.formattedName} and a karambwan at once, at $health hitpoints.")
        // The food goes first: a karambwan would hold the food back.
        if (!inventory.clickItem(1, food.id, food.index)) return false
        inventory.clickItem(1, Food.KARAMBWAN.id, karambwan)
        return waitFor(2.seconds) { bot.inventory[food.index]?.id != food.id }
    }

    /**
     * Records that a skilled bot with fewer than [PACKED] karambwans wants more, so that it buys them.
     */
    fun requestStock(bot: Bot) {
        if (!skilled(bot) || !bot.canUseWantedItem(Food.KARAMBWAN.id)) return
        val owned = bot.inventory.computeAmountForId(Food.KARAMBWAN.id) +
            bot.bank.computeAmountForId(Food.KARAMBWAN.id)
        if (owned < PACKED) BotTradeIntentions.recordStockTarget(bot, Food.KARAMBWAN.id, STOCK)
    }

    /**
     * Withdraws a skilled bot's karambwans from its open bank, before the rest of its food is counted and taken.
     */
    suspend fun pack(bot: Bot) {
        if (!skilled(bot)) return
        requestStock(bot)
        val missing = PACKED - bot.inventory.computeAmountForId(Food.KARAMBWAN.id)
        val amount = minOf(missing, bot.bank.computeAmountForId(Food.KARAMBWAN.id),
            bot.inventory.computeRemainingSize() - SPARE_SLOTS)
        if (amount > 0) bot.actionHandler.banking.withdraw(Item(Food.KARAMBWAN.id, amount))
    }
}
