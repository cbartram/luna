package engine.bot.coordinator

import api.bot.action.trading.BotExchangeBook
import api.attr.Attr
import api.bot.script.AlchemyPolicy
import api.bot.script.DynamicBotScript
import engine.controllers.Controllers.inWilderness
import game.bot.scripts.skills.AlchemyBotScript
import game.skill.magic.lowHighAlch.AlchemyType
import io.luna.game.model.mob.bot.Bot
import kotlin.time.Duration.Companion.minutes

/**
 * Runs after a combat trip. A bot that can cast High Alchemy banks its loot and alchs in one short stint what is
 * worth more as coins.
 *
 * @author cbartram
 */
internal class LootAlchemyScript(bot: Bot) : DynamicBotScript(bot) {

    companion object {

        /** A stint has to bring at least this many coins over what the loot is otherwise worth. */
        private const val LEAST_GAIN = 1_000L

        private val STINT = 5.minutes

        /** How long the habit rests after a stint that cast nothing, such as without coins for runes. */
        private val REST_MILLIS = 30.minutes.inWholeMilliseconds

        private val rest = Attr.long()

        /** Queues the habit behind the trip that the bot has just chosen. */
        fun followTrip(bot: Bot) {
            // A player who automates the account chooses what is alched.
            if (!bot.isConnectedPlayer && BotExchangeBook.open(bot) && AlchemyPolicy.canHighAlch(bot) &&
                System.currentTimeMillis() >= bot.attributes()[rest.attr]) bot.scriptStack.push(LootAlchemyScript(bot))
        }
    }

    override val actionSafety = ActionSafety.NON_COMBAT
    private var stint: AlchemyBotScript? = null

    override suspend fun run(): Boolean {
        stint?.let {
            if (it.successfulCasts == 0) bot.attributes()[rest.attr] = System.currentTimeMillis() + REST_MILLIS
            return true
        }
        if (bot.inWilderness() || !actionSafety.allows(bot) ||
            AlchemyBotScript.lootGain(bot) < LEAST_GAIN) return true
        val next = AlchemyBotScript(bot, AlchemyType.HIGH, STINT, profit = true, lootOnly = true)
        if (!next.isEligible()) return true
        stint = next
        bot.scriptStack.pushHead(next)
        return false
    }
}
