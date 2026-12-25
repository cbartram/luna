package game.bot.scripts

import api.bot.action.BotExchangeGoods
import api.bot.script.BotScript.ActionSafety
import api.bot.script.ReflexBotScript
import api.predef.ext.*
import engine.controllers.Controllers.inWilderness
import io.luna.game.model.mob.bot.Bot

/**
 * Sends a bot to a bank before it goes on with anything else, while it carries goods of a visit to the Grand Exchange
 * that is over: one that was stopped, or cut short by a logout or a restart. This way they are not sold, dropped or
 * lost in a fight. It waits longer after each try that failed, and [BotExchangeGoods] gives the goods up after a few.
 *
 * @author cbartram
 */
class ExchangeReturnReflexScript @JvmOverloads constructor(bot: Bot,
    private val clock: () -> Long = System::currentTimeMillis) :
    ReflexBotScript(bot) {

    private var retryAt = 0L

    override fun shouldReact(): Boolean {
        if (BotExchangeGoods.ids(bot).isEmpty()) return false
        val stack = bot.scriptStack
        // A visit that goes on, also after a pause, looks after its goods itself.
        if (stack.containsActive(ExchangeVisitBotScript::class.java) ||
            stack.containsActive(ExchangeReturnBotScript::class.java)) return false
        if (!BotExchangeGoods.carried(bot)) {
            BotExchangeGoods.settle(bot)
            return false
        }
        return clock() >= retryAt && ActionSafety.NON_COMBAT.allows(bot) && !bot.inWilderness() &&
            !bot.overlays.hasWindow()
    }

    override suspend fun run(): Boolean {
        if (!shouldReact()) return true
        // 5 minutes after the first try, then 15 and 45.
        var wait = RETRY_MILLIS
        repeat(BotExchangeGoods.failures(bot)) { wait *= 3 }
        retryAt = clock() + wait
        bot.scriptStack.pushHead(ExchangeReturnBotScript(bot))
        return true
    }

    private companion object {
        const val RETRY_MILLIS = 5 * 60_000L
    }
}
