package game.bot.scripts

import api.bot.bank.BankFetch
import api.bot.bank.BankFood
import api.bot.action.BotJungleCure
import api.bot.script.DynamicBotScript
import api.predef.hitpoints
import game.player.item.consume.food.Food
import io.luna.game.model.mob.bot.Bot

/**
 * Goes to the bank for a poisoned bot that carries no cure, when the poison would outlast its health and food. It
 * takes a cure if the bank has one, which [PoisonReflexScript] then drinks. Otherwise it wants a cure, and takes food
 * enough to see the poison out, or to live longer with venom. Being a script and not a reflex, the bot still eats on
 * the way.
 *
 * @author TheLining
 */
class FetchCureBotScript(bot: Bot) : DynamicBotScript(bot) {

    companion object {

        /**
         * What a piece of the food that a bot banks heals, about, to work out how much to take.
         */
        private const val AVERAGE_HEAL = 8

        /**
         * The doses that cure venom: the first turns it into poison.
         */
        private const val VENOM_DOSES = 2

        /**
         * Determines if a bot's poison would kill it, eating everything it carries. Venom never wears off, so it always
         * would.
         */
        fun outlasts(bot: Bot): Boolean =
            bot.status.isVenomed() || bot.status.poisonDamageLeft() >= bot.health + foodHeal(bot)

        /**
         * What all of a bot's carried food heals.
         */
        private fun foodHeal(bot: Bot): Int =
            bot.inventory.filterNotNull().sumOf { (Food.ID_TO_FOOD[it.id]?.heal ?: 0) * it.amount }
    }

    override suspend fun run(): Boolean {
        if (!bot.status.needsAntiPoison() || BotJungleCure.carries(bot)) {
            return true
        }
        bot.log("Poisoned with no cure, and the poison would outlast the bot's health and food. Going to the bank for a cure.")
        val visit = BankFetch.visit(bot, BankFetch.Route.OrHome) {
            val cures = BotJungleCure.banked(bot, if (bot.status.isVenomed()) VENOM_DOSES else 1)
            // Room for the cure never comes from the food that keeps the bot alive.
            if (cures.isNotEmpty() && fetch { cures.forEach { take(it) }; keep(BankFood.ids()); makeRoom() }.fetched) {
                bot.log("Took a cure from the bank.")
                return@visit BankFetch.Result.Fetched
            }
            BotJungleCure.want(bot)
            // No amount of food outlasts venom, so the bot takes enough to fill up once while it looks for a cure.
            val short = if (bot.status.isVenomed()) bot.hitpoints.staticLevel - foodHeal(bot)
                else bot.status.poisonDamageLeft() - bot.health - foodHeal(bot) + 1
            // Food that can't fit counts as none taken.
            if (short > 0 && bot.inventory.computeRemainingSize() > 0 &&
                fetch { food((short + AVERAGE_HEAL - 1) / AVERAGE_HEAL) }.fetched) {
                bot.log("No cure in the bank, so the bot took food against the poison.")
            } else {
                bot.log("No cure or food in the bank for the poison.")
            }
            BankFetch.Result.Fetched
        }
        if (visit == BankFetch.Result.NoBank) bot.log("Could not reach a bank for a cure.")
        return true
    }
}
