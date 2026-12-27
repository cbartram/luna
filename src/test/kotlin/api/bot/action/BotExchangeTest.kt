package api.bot.action

import api.bot.action.trading.BotTradeBuyingPolicy
import api.bot.action.trading.BotTradeIntentions
import api.bot.action.trading.BotTradeItem
import api.bot.action.trading.BotTradeManager
import api.bot.action.trading.BotTradePurpose
import com.google.common.collect.ImmutableSet
import game.player.item.consume.food.Food
import io.luna.game.model.def.WantedItemDefinition
import io.luna.game.model.item.shop.BuyPolicy
import io.luna.game.model.item.shop.Currency
import io.luna.game.model.item.shop.RestockPolicy
import io.luna.game.model.item.shop.Shop
import io.luna.game.model.mob.Npc
import io.luna.game.model.`object`.GameObject
import api.bot.script.InventoryProductionFixtures
import api.predef.ext.totalItemAmount
import engine.bot.dashboard.BotWealth
import engine.exchange.ExchangeOffersInterface
import engine.exchange.ExchangeResult
import engine.exchange.ExchangeWorld
import engine.exchange.Items
import engine.exchange.Items.COINS
import engine.exchange.Items.LOGS
import engine.exchange.Items.LOGS_NOTE
import engine.exchange.OfferType
import io.luna.game.model.item.Item
import io.luna.game.model.mob.bot.Bot
import io.luna.util.parser.impl.ImportedWidgets
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.mockito.Mockito.CALLS_REAL_METHODS
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoMoreInteractions
import org.mockito.Mockito.mockStatic
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.Mockito.`when`
import java.nio.file.Path

/**
 * What bots count of their Grand Exchange offers, what they therefore no longer buy elsewhere, and that nothing about
 * them changes while the exchange is closed.
 *
 * @author cbartram
 */
internal class BotExchangeTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun items() {
            // The wants of a bot look at equipment.
            InventoryProductionFixtures.initializeCombat()
            Items.initialize()
        }

        @JvmStatic
        @AfterAll
        fun removeItems() = Items.close()
    }

    @TempDir
    lateinit var folder: Path

    private lateinit var server: ExchangeWorld
    private var sellers = 0

    /** Runs [check] as with a cache that has the screens, which the published one does not. */
    private fun withScreens(check: () -> Unit) {
        server = ExchangeWorld(folder)
        mockStatic(ImportedWidgets::class.java, CALLS_REAL_METHODS).use { widgets ->
            widgets.`when`<Boolean> { ImportedWidgets.isInCache(ExchangeOffersInterface.SCREEN) }.thenReturn(true)
            widgets.`when`<Boolean> { ImportedWidgets.isInCache(ExchangeOffersInterface.ITEMS) }.thenReturn(true)
            check()
        }
    }

    private fun bot(name: String = "alice"): Bot {
        val bot = server.create(name, listOf(Item(LOGS_NOTE, 50), Item(COINS, 10_000)))
        `when`(bot.isBot).thenReturn(true)
        `when`(server.world.economy.peekPrice(LOGS)).thenReturn(10L)
        `when`(server.world.economy.peekPrice(LOGS_NOTE)).thenReturn(10L)
        return bot
    }

    private fun place(bot: Bot, type: OfferType, quantity: Int, price: Int) {
        val session = server.service.open(bot)
        session.setUp(type)
        session.itemId = LOGS
        session.quantity = quantity
        session.price = price
        assertTrue(session.confirm() is ExchangeResult.Placed)
        session.close()
        server.settle()
    }

    /** Another account sells [quantity] logs, which fills the buy offers for them. */
    private fun fill(quantity: Int) {
        val seller = server.create("seller${++sellers}", listOf(Item(LOGS_NOTE, quantity)))
        place(seller, OfferType.SELL, quantity, 1)
        server.settle()
    }

    @Test
    fun whatAnOpenBuyOfferBoughtIsOnItsWayAndTheRestIsNot() = withScreens {
        val bot = bot()
        val owned = bot.totalItemAmount(LOGS)
        place(bot, OfferType.BUY, 100, 10)
        server.settle()
        assertEquals(0, bot.incomingAmount(LOGS))

        fill(40)

        assertEquals(40, bot.incomingAmount(LOGS))
        assertEquals(40, bot.incomingAmount(LOGS_NOTE))
        // What waits to be collected counts in what the offers hold.
        assertEquals(40, bot.heldAmount(LOGS))
        assertEquals(owned, bot.totalItemAmount(LOGS))
    }

    @Test
    fun aSaleIsHeldAndComesBackOnItsWayWhenItIsAborted() = withScreens {
        val bot = bot()
        place(bot, OfferType.SELL, 30, 10)

        assertEquals(30, bot.heldAmount(LOGS))
        assertEquals(0, bot.incomingAmount(LOGS))
        assertEquals(20, bot.totalItemAmount(LOGS))

        val session = server.service.open(bot)
        session.abort(0)
        session.close()
        assertEquals(30, bot.incomingAmount(LOGS))
        assertEquals(30, bot.heldAmount(LOGS))
    }

    @Test
    fun theWealthOfABotIsTheSameAfterPlacing() = withScreens {
        val bot = bot()
        fun wealth() = BotWealth(server.world).of(bot)
        `when`(server.world.economy.peekPrice(COINS)).thenReturn(1L)
        val before = wealth()
        assertEquals(10_500, before)

        place(bot, OfferType.SELL, 30, 25)
        assertEquals(before, wealth())
        place(bot, OfferType.BUY, 100, 40)
        // The sale and the purchase are of the same account, so nothing trades.
        assertEquals(before, wealth())
    }

    @Test
    fun lowerLeavesWhatIsNotOnItsWay() = withScreens {
        val bot = bot()
        place(bot, OfferType.BUY, 100, 10)
        assertEquals(100, BotExchangeStock.lower(bot, LOGS, 100))
        fill(30)

        assertEquals(70, BotExchangeStock.lower(bot, LOGS, 100))
        assertEquals(70, BotExchangeStock.lower(bot, LOGS_NOTE, 100))
        assertEquals(0, BotExchangeStock.lower(bot, LOGS, 10))
        assertEquals(10, BotExchangeStock.lower(bot, COINS, 10))
    }

    @Test
    fun foodIsNeverLoweredForABotWithoutAny() = withScreens {
        val bot = bot()
        val food = Food.SHRIMP.id
        val session = server.service.open(bot)
        session.setUp(OfferType.BUY)
        session.itemId = food
        session.quantity = 10
        session.price = 5
        assertTrue(session.confirm() is ExchangeResult.Placed)
        session.close()
        server.settle()
        val seller = server.create("cook", List(10) { Item(food) })
        val sale = server.service.open(seller)
        sale.setUp(OfferType.SELL)
        sale.itemId = food
        sale.quantity = 10
        sale.price = 1
        assertTrue(sale.confirm() is ExchangeResult.Placed)
        sale.close()
        server.settle()
        assertEquals(10, bot.incomingAmount(food))

        assertEquals(20, BotExchangeStock.lower(bot, food, 20))
        check(bot.bank.add(Item(food)))
        assertEquals(10, BotExchangeStock.lower(bot, food, 20))
    }

    @Test
    fun anOfferLowersWhatIsBoughtForAWantOnceAndLeavesTheWant() = withScreens {
        val bot = bot()
        BotTradeIntentions.recordStockTarget(bot, LOGS, 200)
        fun bought() = BotTradeIntentions.purchases(bot).find { it.id == LOGS }?.target
        fun asked() = BotTradeBuyingPolicy.demand(bot, LOGS)?.target
        fun wanted() = BotTradeIntentions.supplyDemand(bot, LOGS)?.target
        assertEquals(200, bought())
        assertEquals(200, asked())

        // An open offer lowers nothing.
        place(bot, OfferType.BUY, 150, 10)
        server.settle()
        assertEquals(200, bought())
        assertEquals(200, asked())

        // What it bought of it: the rest is bought, and lowered once, not twice.
        fill(30)
        assertEquals(170, bought())
        assertEquals(170, asked())
        assertEquals(200, wanted())

        // All of it, with the 50 logs that the bot has.
        fill(120)
        assertNull(bought())
        assertNull(asked())
        assertEquals(200, wanted())
    }

    @Test
    fun whatAnActivityNeedsNowIsBoughtAsBefore() = withScreens {
        val bot = bot()
        stockLogs()
        place(bot, OfferType.BUY, 500, 10)
        fill(500)

        assertEquals(100, BotSupplySources.quote(bot, LOGS, 100)!!.quantity)
        assertEquals(100, BotSupplyPurchase(bot, bot.actionHandler).shopQuote(LOGS, 100)!!.item.amount)
    }

    @Test
    fun nothingIsOnItsWayWhileTheExchangeTakesNoNewOffers() = withScreens {
        val bot = bot()
        place(bot, OfferType.BUY, 100, 10)
        server.service.isEnabled = false
        assertFalse(BotExchangeStock.usable(bot))
        refusesToStart(bot)

        server.service.isEnabled = true
        fill(100)
        assertEquals(100, bot.incomingAmount(LOGS))
        server.service.isEnabled = false

        // The goods wait, and the bot restocks as if it had none coming. They are still its own.
        assertEquals(0, bot.incomingAmount(LOGS))
        assertEquals(150, BotExchangeStock.lower(bot, LOGS, 150))
        assertEquals(100, bot.heldAmount(LOGS))

        server.service.isEnabled = true
        assertEquals(100, bot.incomingAmount(LOGS))
    }

    @Test
    fun nothingChangesForABotWhileTheExchangeIsClosed() = withScreens {
        server.enabled = false
        server.service.isEnabled = false
        val bot = bot()
        stockLogs()
        val want = WantedItemDefinition(LOGS, 10, 200, -1, -1,
            WantedItemDefinition.WantedItemPriority.STANDARD, ImmutableSet.of())

        assertEquals(100, BotSupplySources.quote(bot, LOGS, 100)!!.quantity)
        assertEquals(want, BotExchangeStock.lower(bot, want))
        assertEquals(150, BotExchangeStock.lower(bot, LOGS, 150))
        val selected = BotTradeManager.affordablePurchases(
            listOf(BotTradeItem(Item(LOGS, 10), 10, BotTradePurpose.BUY, bot)),
            listOf(BotTradeItem(Item(COINS, 1_000), 1, BotTradePurpose.SELL, bot)))
        assertEquals(10, selected.single().item.amount)

        // A visit to a bank makes the one click that opens it, and no other.
        val booth = mock(GameObject::class.java)
        val handler = bot.actionHandler
        `when`(handler.exchange).thenReturn(BotExchangeActionHandler(bot, handler))
        runBlocking<Unit> {
            `when`(handler.interactions.interact(2, booth)).thenReturn(false)
            BotBankingActionHandler(bot, handler).open(booth)
            verify(handler.interactions).interact(2, booth)
        }
        verifyNoMoreInteractions(handler.interactions)
        refusesToStart(bot)
    }

    @Test
    fun aCacheWithoutTheScreensIsClosedToBots() {
        server = ExchangeWorld(folder)
        mockStatic(ImportedWidgets::class.java, CALLS_REAL_METHODS).use { widgets ->
            widgets.`when`<Boolean> { ImportedWidgets.isInCache(ExchangeOffersInterface.SCREEN) }.thenReturn(false)
            val bot = bot()
            assertFalse(BotExchangeStock.usable(bot))
            refusesToStart(bot)
        }
    }

    @Test
    fun onlyRealBotsWithASaveMayTrade() = withScreens {
        val temporary = bot("temporary")
        `when`(temporary.isTemporary).thenReturn(true)
        assertFalse(BotExchangeStock.usable(temporary))

        val event = bot("event")
        `when`(event.isEventBot).thenReturn(true)
        assertFalse(BotExchangeStock.usable(event))
        assertTrue(BotExchangeStock.usable(bot()))
    }

    /** No step begins, and the bot neither walks nor clicks. */
    private fun refusesToStart(bot: Bot) = runBlocking<Unit> {
        val handler = BotActionHandler(bot)
        val closed = BotExchangeResult.Failed(BotExchangeFailure.CLOSED)
        assertEquals(closed, handler.exchange.open())
        assertEquals(closed, handler.exchange.buy(LOGS, 1, 1))
        assertEquals(closed, handler.exchange.sell(LOGS, 1, 1))
        assertEquals(closed, handler.exchange.abort(0))
        assertFalse(handler.exchange.hasReady())
        verifyNoInteractions(bot.output, bot.navigator)
    }

    /** A general store that sells logs, which quotes are read from. */
    private fun stockLogs() {
        val shop = Shop(server.world, "Logs", RestockPolicy.DEFAULT, BuyPolicy.ALL, Currency.COINS)
        check(shop.items.add(Item(LOGS, 500)))
        val seller = mock(Npc::class.java)
        `when`(seller.id).thenReturn(522)
        shop.registerNpcSeller(Shop.NpcSeller(seller.id, 2, null, null))
        `when`(server.world.shops.values()).thenReturn(listOf(shop))
    }
}
