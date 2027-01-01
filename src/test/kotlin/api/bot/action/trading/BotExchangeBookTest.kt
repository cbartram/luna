package api.bot.action.trading

import api.bot.script.InventoryProductionFixtures
import api.predef.world
import com.google.common.collect.ImmutableSet
import com.google.common.collect.Iterators
import engine.bot.coordinator.MerchantingCoordinator
import engine.exchange.ExchangeDepth.Level
import engine.exchange.ExchangeOffersInterface
import engine.exchange.ExchangeResult
import engine.exchange.ExchangeWorld
import engine.exchange.Items
import engine.exchange.Items.COINS
import engine.exchange.Items.FEATHER
import engine.exchange.Items.LOGS
import engine.exchange.Items.LOGS_NOTE
import engine.exchange.OfferType
import game.bot.scripts.trading.TradeBotScript
import io.luna.game.model.def.WantedItemDefinition
import io.luna.game.model.def.WantedItemDefinition.WantedItemPriority
import io.luna.game.model.item.Item
import io.luna.game.model.item.economy.WorldEconomy
import io.luna.game.model.mob.bot.Bot
import io.luna.util.parser.impl.ImportedWidgets
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.mockito.Mockito.CALLS_REAL_METHODS
import org.mockito.Mockito.anyInt
import org.mockito.Mockito.anyLong
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockStatic
import org.mockito.Mockito.`when`
import java.nio.file.Path

/**
 * What bots do with the standing offers of others: the price that they go to, what a bot that is short of coins sells, and
 * where it counts as supply.
 *
 * @author cbartram
 */
internal class BotExchangeBookTest {

    companion object {
        private const val GUIDE = 100L

        @JvmStatic
        @BeforeAll
        fun items() {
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

    private val economy = mock(WorldEconomy::class.java)
    private val originalEconomy = world.economy

    @AfterEach
    fun restoreEconomy() {
        `when`(world.economy).thenReturn(originalEconomy)
    }

    /** Runs [check] as with a cache that has the screens of the exchange. */
    private fun withScreens(check: () -> Unit) {
        server = ExchangeWorld(folder)
        mockStatic(ImportedWidgets::class.java, CALLS_REAL_METHODS).use { widgets ->
            widgets.`when`<Boolean> { ImportedWidgets.isInCache(ExchangeOffersInterface.SCREEN) }.thenReturn(true)
            widgets.`when`<Boolean> { ImportedWidgets.isInCache(ExchangeOffersInterface.ITEMS) }.thenReturn(true)
            check()
        }
    }

    private fun bot(vararg bank: Item, name: String = "alice"): Bot {
        val bot = server.create(name, emptyList())
        `when`(bot.isBot).thenReturn(true)
        `when`(bot.usernameHash).thenReturn(name.hashCode().toLong())
        `when`(economy.getPrice(anyInt())).thenReturn(GUIDE)
        `when`(economy.getRealPrice(anyInt())).thenReturn(GUIDE.toDouble())
        `when`(economy.peekPrice(anyInt())).thenReturn(GUIDE)
        `when`(world.economy).thenReturn(economy)
        `when`(server.world.economy).thenReturn(economy)
        `when`(bot.world.botManager.scheduleService.getLogoutRequest(anyLong())).thenReturn(null)
        InventoryProductionFixtures.bank(bot, *bank)
        return bot
    }

    /** An offer of somebody else, or of [owner]. */
    private fun offer(type: OfferType, id: Int, quantity: Int, price: Int, owner: Bot = bot(name = "other$price$type")) {
        val given = if (type == OfferType.BUY) Item(COINS, quantity * price) else
            Item(if (id == LOGS) LOGS_NOTE else id, quantity)
        InventoryProductionFixtures.inventory(owner, given)
        val session = server.service.open(owner)
        session.setUp(type)
        session.itemId = id
        session.quantity = quantity
        session.price = price
        assertTrue(session.confirm() is ExchangeResult.Placed)
        session.close()
        server.settle()
    }

    private fun lot(bot: Bot, atOnce: Boolean = false) =
        BotExchangeSelling.lots(bot, 100, atOnce = atOnce).singleOrNull { it.itemId == LOGS }

    /** One that has coins, so that it is in no hurry, and asks more than the guide price. */
    private fun patientSeller(): Bot = (0..100).asSequence()
        .map { bot(Item(LOGS, 10), Item(COINS, 100_000), name = "seller$it") }.first { lot(it)!!.price > GUIDE }

    @Test
    fun aSellerTakesWhatSomebodyAlreadyPays() = withScreens {
        val bot = patientSeller()
        val asked = lot(bot)!!.price
        offer(OfferType.BUY, LOGS, 6, 90)

        assertEquals(90, lot(bot)!!.price)
        assertEquals(10, lot(bot)!!.quantity)
    }

    @Test
    fun aSellerDoesNotLowerAWholeLotForAFewOfIt() = withScreens {
        val bot = patientSeller()
        val asked = lot(bot)!!.price
        offer(OfferType.BUY, LOGS, 4, 90)

        assertEquals(asked, lot(bot)!!.price)
    }

    @Test
    fun aSellerDoesNotGoFarBelowTheGuidePrice() = withScreens {
        val bot = patientSeller()
        val asked = lot(bot)!!.price
        offer(OfferType.BUY, LOGS, 10, 89)

        assertEquals(asked, lot(bot)!!.price)
    }

    @Test
    fun aBuyerPaysWhatSomebodyAlreadyAsksUpToItsCeiling() = withScreens {
        val bot = bot()
        offer(OfferType.SELL, LOGS, 10, 108)

        assertEquals(108, BotExchangeBook.bidMeeting(bot, LOGS, GUIDE, 97, 120, 10))
        // Less than half of what it wants, more than it pays, and nothing to raise.
        assertNull(BotExchangeBook.bidMeeting(bot, LOGS, GUIDE, 97, 120, 21))
        assertNull(BotExchangeBook.bidMeeting(bot, LOGS, GUIDE, 97, 107, 10))
        assertNull(BotExchangeBook.bidMeeting(bot, LOGS, GUIDE, 108, 120, 10))
    }

    @Test
    fun nothingIsTakenThatCostsFarMoreThanTheGuidePrice() = withScreens {
        val bot = bot()
        offer(OfferType.SELL, LOGS, 10, 111)

        assertNull(BotExchangeBook.bidMeeting(bot, LOGS, GUIDE, 97, 200, 10))
        assertTrue(BotExchangeBook.supply(bot, LOGS).isEmpty())
    }

    @Test
    fun anOpenSaleMovesToABuyerWithoutWaitingForItsStep() = withScreens {
        val bot = bot()
        offer(OfferType.SELL, LOGS, 10, 104, bot)
        assertTrue(BotExchangeSelling.endings(bot, purchases = { emptyList() }).isEmpty())
        offer(OfferType.BUY, LOGS, 8, 95)

        val ending = BotExchangeSelling.endings(bot, purchases = { emptyList() }).single()

        assertEquals(95, ending.next)
        assertFalse(ending.givesUp)
    }

    @Test
    fun aBotShortOfCoinsSellsOnlyWhatIsBoughtNow() = withScreens {
        val broke = bot(Item(LOGS, 500), Item(FEATHER, 500), name = "broke")
        assertNull(lot(broke, atOnce = true))
        assertNull(MerchantingCoordinator.cashVisit(broke))
        offer(OfferType.BUY, LOGS, 40, 92)

        val lot = lot(broke, atOnce = true)!!

        assertEquals(40, lot.quantity)
        assertEquals(92, lot.price)
        val visit = MerchantingCoordinator.cashVisit(broke)!!
        assertTrue(visit.sells(LOGS))
        assertFalse(visit.sells(FEATHER))
        assertEquals(LOGS, visit.firstSale)
    }

    @Test
    fun aVisitForCoinsLeavesTheOffersOfABotThatHasSomeAlone() = withScreens {
        val rich = bot(Item(LOGS, 500), Item(COINS, 200_000), name = "rich")
        val bid = BotExchangeBuying.Bid(FEATHER, 10, 95, BotExchangeBuying.Want.TRAINING, "feather", 10, 0, GUIDE, null, null)
        offer(OfferType.BUY, FEATHER, 10, 95, rich)
        BotExchangeBuying.remember(rich, bid)
        offer(OfferType.BUY, LOGS, 40, 92)

        val visit = BotExchangeSelling.plan(rich, share = { 1.0 }, roll = { 0.0 }, cash = true)

        assertEquals(listOf(LOGS), visit.sales.map { it.itemId })
        assertTrue(visit.endings.isEmpty())
        assertTrue(visit.atOnce)
    }

    @Test
    fun aSmallLotIsWorthATripOnlyForSomebodyWhoBuysIt() = withScreens {
        val bot = bot(Item(LOGS, 500))
        fun small() = BotExchangeSelling.lots(bot, 100_000).map { it.quantity }
        assertTrue(small().isEmpty())
        offer(OfferType.BUY, LOGS, 499, 100)
        assertTrue(small().isEmpty())
        offer(OfferType.BUY, LOGS, 1, 99)

        assertEquals(listOf(500), small())
    }

    @Test
    fun aBotSeesWhatIsOnSaleUpToItsLimit() = withScreens {
        val bot = bot(Item(COINS, 100_000))
        offer(OfferType.SELL, LOGS, 10, 99)
        assertTrue(BotExchangeBook.open(bot))
        assertEquals(10, BotExchangeBook.onSale(bot, LOGS, 100, 10)!!.quantity)
        assertNull(BotExchangeBook.onSale(bot, LOGS, 98, 10))
    }

    @Test
    fun whatIsOnSaleCountsAsSupplyOfTheMarketAtTheDesks() = withScreens {
        val bot = bot(Item(COINS, 100_000))
        offer(OfferType.SELL, LOGS, 10, 99)
        offer(OfferType.SELL, LOGS, 5, 105)

        assertEquals(listOf(Level(99, 10), Level(105, 5)), BotExchangeBook.supply(bot, LOGS))
        assertEquals(listOf(BotFoodDemand.Basket(LOGS, 10, 99), BotFoodDemand.Basket(LOGS, 5, 105)),
            TradeBotScript.carriedSupply(bot, setOf(LOGS)))
        assertTrue(TradeBotScript.carriedSupply(bot, setOf(LOGS), listOf(BotMarketplace.CANIFIS)).isEmpty())
    }

    @Test
    fun aTargetedPurchaseSetsOffForWhatIsOnSale() = withScreens {
        val bot = bot(Item(COINS, 100_000))
        assertNull(TradeBotScript.buySpecific(bot, LOGS, 10))
        offer(OfferType.SELL, LOGS, 10, 109)

        val trade = TradeBotScript.buySpecific(bot, LOGS, 10)

        assertNotNull(trade)
        assertEquals(BotMarketplace.VARROCK, trade!!.profitMarketplace())
    }

    @Test
    fun aNeedOfRightNowIsOfferedForOnlyWhileItIsOnSale() = withScreens {
        val bot = bot(Item(COINS, 100_000))
        BotTradeIntentions.recordStockTarget(bot, LOGS, 50)
        val wanted = listOf(WantedItemDefinition(LOGS, -1, 50, -1, -1, WantedItemPriority.URGENT, ImmutableSet.of()))
        `when`(bot.preferences.temporaryWantedItems).thenAnswer {
            Iterators.unmodifiableIterator(emptyList<WantedItemDefinition>().iterator())
        }
        fun bids() = BotExchangeBuying.bids(bot, 8, share = 0.5, purchases = { wanted })
        assertTrue(bids().isEmpty())
        assertTrue(BotExchangeNeeds.units(bot(Item(COINS, 1), name = "eve"), LOGS) > 0, "the need counts")
        offer(OfferType.SELL, LOGS, 50, 110)

        assertEquals(110, bids().single().price)
    }

    @Test
    fun noPriceLeadsFurtherAwayFromWhatAnItemUsuallyCosts() = withScreens {
        val bot = bot()
        fun lowest(usual: Long) = `when`(economy.usualPrice(LOGS)).thenReturn(usual)
            .let { BotExchangePricing.lowest(bot, LOGS, GUIDE) to BotExchangeBook.least(bot, LOGS, GUIDE) }
        fun highest(usual: Long) = `when`(economy.usualPrice(LOGS)).thenReturn(usual)
            .let { BotExchangePricing.highest(bot, LOGS, GUIDE) to BotExchangeBook.most(bot, LOGS, GUIDE) }

        assertEquals(20L to 90L, lowest(100))
        assertEquals(80L to 90L, lowest(400))
        assertEquals(100L to 100L, lowest(1_000))
        assertEquals(500L to 110L, highest(100))
        assertEquals(105L to 105L, highest(21))
        assertEquals(100L to 100L, highest(20))
    }

    @Test
    fun firstPricesLieOnTheirOwnSideOfTheGuidePrice() = withScreens {
        val bots = (0..60).map { bot(name = "bot$it") }

        assertTrue(bots.all { BotExchangePricing.firstSalePercent(it, LOGS, hurried = false) in 0.0..10.0 })
        assertTrue(bots.all { BotExchangePricing.firstSalePercent(it, LOGS, hurried = true) in -5.0..0.0 })
        assertTrue(bots.all { BotExchangePricing.firstBidPercent(it, LOGS, urgent = false) in -10.0..0.0 })
        assertTrue(bots.all { BotExchangePricing.firstBidPercent(it, LOGS, urgent = true) in 0.0..10.0 })
    }

    @Test
    fun allOfItIsEmptyWhileTheExchangeIsClosed() = withScreens {
        val bot = bot(Item(LOGS, 10))
        offer(OfferType.SELL, FEATHER, 10, 100)
        offer(OfferType.BUY, LOGS, 10, 95)
        server.service.isEnabled = false

        assertTrue(BotExchangeBook.supply(bot, FEATHER).isEmpty())
        assertNull(BotExchangeBook.wanted(bot, LOGS, 1, 10))
        assertNull(BotExchangeBook.onSale(bot, FEATHER, 100, 10))
        assertTrue(TradeBotScript.carriedSupply(bot, setOf(FEATHER)).isEmpty())
        assertEquals(BotMarketplace.entries, BotMarketplace.trading(bot))
    }
}
