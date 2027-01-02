package game.bot.scripts.giantLair

import api.bot.Suspendable.waitFor
import api.bot.action.trading.BotTradeIntentions
import api.bot.bank.BankFetch
import api.bot.inventory.ProductionExecution
import api.bot.script.BotScript
import api.bot.script.BotScriptData
import api.predef.*
import engine.bot.gear.BotItemTracker.Companion.itemTracker
import game.npc.spawn.varrock.ZaffInfusion
import game.skill.crafting.battlestaffCrafting.Battlestaff.Companion.BATTLESTAFF
import game.skill.crafting.battlestaffCrafting.MakeBryophytasStaffAction
import game.skill.magic.BryophytasStaff
import io.luna.game.model.Position
import io.luna.game.model.item.Item
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.brain.BotActivityWeights
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Makes Bryophyta's staff of an essence and a battlestaff. A bot with the Crafting level does it at the bank, and any other
 * pays Zaff. Afterwards the bot wears the staff or sells it like any other weapon.
 *
 * @author cbartram
 */
class InfuseStaffBotScript(bot: Bot) : BotScript(bot) {

    companion object {

        private const val COINS = 995

        /**
         * In front of Zaff in his shop.
         */
        private val SHOP = Position(3203, 3433)

        private fun canCraft(bot: Bot) = bot.crafting.staticLevel >= MakeBryophytasStaffAction.LEVEL

        private fun canPay(bot: Bot) =
            bot.itemTracker.count(COINS) >= ZaffInfusion.FEE + BotActivityWeights.STARTER_COIN_TARGET

        /**
         * Whether [bot] has an essence and a battlestaff, and the level or the coins to join them.
         */
        fun eligible(bot: Bot): Boolean = bot.itemTracker.contains(BryophytasStaff.ESSENCE) &&
            bot.itemTracker.contains(BATTLESTAFF) && (canCraft(bot) || canPay(bot))

        /**
         * Keeps the essence of a [bot] that can use it, and makes it get a battlestaff. Others sell theirs.
         */
        fun plan(bot: Bot) {
            if (!bot.itemTracker.contains(BryophytasStaff.ESSENCE) || !canCraft(bot) && !canPay(bot)) return
            BotTradeIntentions.recordStockTarget(bot, BryophytasStaff.ESSENCE, 1)
            BotTradeIntentions.recordStockTarget(bot, BATTLESTAFF, 1)
        }
    }

    private val materials = listOf(Item(BATTLESTAFF), Item(BryophytasStaff.ESSENCE))

    override suspend fun run(): Boolean {
        if (!eligible(bot)) return true
        val crafts = canCraft(bot)
        val fetched = withTimeoutOrNull(4.minutes) {
            BankFetch.fetch(bot, BankFetch.Route.OrHome) {
                take(materials)
                if (!crafts) take(COINS, ZaffInfusion.FEE)
                bankRest()
            }.fetched
        } == true
        if (!fetched) return true
        if (crafts) ProductionExecution.makeItem(bot, BATTLESTAFF, BryophytasStaff.ESSENCE, materials) else payZaff()
        if (waitFor(10.seconds) { bot.inventory.contains(BryophytasStaff.EMPTY) }) bot.log("Made Bryophyta's staff.")
        return true
    }

    private suspend fun payZaff() {
        if (withTimeoutOrNull(5.minutes) { handler.webWalkTo(SHOP, radius = 3) } != true) return
        val zaff = bot.world.locator.findNpcs(bot, 12) { it.id == ZaffInfusion.ZAFF }.firstOrNull() ?: return
        handler.inventory.useItem(BryophytasStaff.ESSENCE).onNpc(zaff) { bot.isAlive }
    }

    override fun snapshot(): BotScriptData? = null
}
