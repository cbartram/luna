package game.bot.scripts.trading

import api.bot.action.BotShopClaims
import api.bot.action.trading.BotArmourStock
import api.bot.action.trading.BotExchangeSelling.Lot
import api.bot.bank.BankFetch
import api.bot.script.DynamicBotScript
import api.predef.ext.get
import engine.controllers.Controllers.inWilderness
import io.luna.game.model.EntityState
import game.bot.scripts.ExchangeVisitBotScript
import io.luna.game.model.item.Item
import io.luna.game.model.item.shop.Currency
import io.luna.game.model.item.shop.ShopInterface
import io.luna.game.model.mob.bot.Bot
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.minutes

/**
 * Buys the piece of armour of a [BotArmourStock.Pick] in its shop and hands it to a visit of the Grand Exchange, which
 * offers it there.
 *
 * @author cbartram
 */
internal class ArmourStockScript(bot: Bot, private val pick: BotArmourStock.Pick) : DynamicBotScript(bot) {

    private var opened: ShopInterface? = null

    override suspend fun run(): Boolean {
        val shop = pick.shop ?: return true
        var bought = 0
        // A bot that wants to wear the piece goes first, and the merchant never takes the last one.
        val claimed = BotShopClaims.claimed(bot, pick.itemId)
        if (claimed > 0 && shop.items.computeAmountForId(pick.stockId) - claimed <= 1) return true
        // Gear errands leave this piece to the merchant while it is on its way.
        BotShopClaims.claim(bot, pick.itemId, 1)
        bot.log("Merchant stock: going to buy item ${pick.stockId} at ${shop.name} for about ${pick.cost} coins, " +
            "to ask ${pick.price}.")
        withTimeoutOrNull(8.minutes) {
            val coins = Currency.COINS.id
            // The price can rise on the way, so the bot takes a little more than the last one that it saw.
            val limit = pick.cost + pick.cost / PRICE_MARGIN
            if (wallet() < limit) {
                val missing = limit - wallet()
                if (!BankFetch.fetch(bot, BankFetch.Route.OrHome, allowed = ::current) {
                        take(coins, missing)
                    }.fetched) return@withTimeoutOrNull
            }
            opened = handler.shop.travelToShop(shop, ::current) ?: return@withTimeoutOrNull
            // The stock and the price can have changed on the way.
            val cost = BotArmourStock.cost(shop, pick.stockId)
            if (!current() || cost == null || cost > limit || !BotArmourStock.covers(bot, pick.itemId, pick.price, cost) ||
                cost > BotArmourStock.budget(bot) || wallet() < cost ||
                !bot.inventory.hasSpaceFor(Item(pick.stockId, 1))) return@withTimeoutOrNull
            val before = bot.inventory.computeNonDynamicAmountForId(pick.stockId)
            val cash = wallet()
            handler.shop.buyQuoted(shop, pick.stockId, 1, cost)
            bought = bot.inventory.computeNonDynamicAmountForId(pick.stockId) - before
            val spent = cash - wallet()
            if (bought != 1 || spent !in 1..cost) return@withTimeoutOrNull
            BotArmourStock.bought(bot, pick.itemId, bought, spent.toLong())
            bot.scriptStack.softPushHead(visit(bot, pick))
        }
        if (bought != 1) bot.log("Merchant stock: came back from ${shop.name} without item ${pick.stockId}.")
        return true
    }

    private fun wallet(): Int = bot.inventory.computeNonDynamicAmountForId(Currency.COINS.id)

    private fun current(): Boolean = bot.state == EntityState.ACTIVE && !bot.client.isPendingLogout &&
        !bot.inWilderness() && isActionSafe() &&
        bot.scriptStack.current() === this

    override suspend fun finish() {
        // A piece that was bought counts with the merchant from then on.
        BotArmourStock.done(bot, pick.itemId)
        BotShopClaims.release(bot, pick.itemId)
        if (opened != null && bot.overlays[ShopInterface::class] === opened) bot.overlays.closeWindows()
        opened = null
    }

    companion object {

        /** The part of the last price that the bot takes along on top of it, as one in this many. */
        private const val PRICE_MARGIN = 20

        /** The visit that offers the piece of a pick. */
        fun visit(bot: Bot, pick: BotArmourStock.Pick): ExchangeVisitBotScript = ExchangeVisitBotScript(bot,
            listOf(Lot(pick.itemId, pick.quantity, pick.price, pick.guide, pick.quantity)), stock = true)

        /** The script for what a merchant puts on sale now, or `null`. */
        fun select(bot: Bot): DynamicBotScript? {
            val pick = BotArmourStock.pick(bot) ?: return null
            return if (pick.shop == null) visit(bot, pick) else ArmourStockScript(bot, pick)
        }
    }
}
