package engine.bot.coordinator

import api.bot.script.DynamicBotScript
import api.predef.magic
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

        /** Queues the habit behind the trip that the bot has just chosen. */
        fun followTrip(bot: Bot) {
            if (bot.magic.staticLevel >= AlchemyType.HIGH.level) bot.scriptStack.push(LootAlchemyScript(bot))
        }
    }

    override val actionSafety = ActionSafety.NON_COMBAT
    private var cast = false

    override suspend fun run(): Boolean {
        if (cast || bot.inWilderness() || !actionSafety.allows(bot) ||
            AlchemyBotScript.lootGain(bot) < LEAST_GAIN) return true
        cast = true
        val stint = AlchemyBotScript(bot, AlchemyType.HIGH, STINT, profit = true, lootOnly = true)
        if (!stint.isEligible()) return true
        bot.scriptStack.pushHead(stint)
        return false
    }
}
