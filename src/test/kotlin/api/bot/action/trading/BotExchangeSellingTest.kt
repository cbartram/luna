package api.bot.action.trading

import api.bot.action.BotExchangeGoods
import api.bot.script.BotHerbalist
import com.google.common.collect.ImmutableSet
import com.google.common.collect.Iterators
import engine.bot.coordinator.MerchantingCoordinator
import engine.exchange.ExchangeDisk
import engine.exchange.ExchangeService
import engine.exchange.ExchangeSettings
import game.bot.scripts.ExchangeVisitBotScript
import io.luna.game.model.def.WantedItemDefinition
import io.luna.game.model.mob.bot.schedule.BotScheduleService
import java.time.Instant
import api.bot.script.InventoryProductionFixtures
import api.predef.herblore
import api.predef.world
import engine.exchange.ExchangeOffersInterface
import engine.exchange.ExchangeResult
import engine.exchange.ExchangeWorld
import engine.exchange.Items
import engine.exchange.Items.COINS
import engine.exchange.Items.FEATHER
import engine.exchange.Items.LOGS
import engine.exchange.Items.LOGS_NOTE
import engine.exchange.OfferType
import io.luna.game.model.item.economy.WorldEconomy
import io.luna.game.model.def.WidgetDefinition
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.SkillSet
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.brain.BotActivity
import io.luna.util.parser.impl.ImportedWidgets
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.ArgumentMatchers.anyLong
import org.mockito.Mockito.CALLS_REAL_METHODS
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.spy
import org.mockito.Mockito.verifyNoInteractions
import api.bot.script.ProductionPlan
import api.bot.script.ProductionRecipe
import engine.trade.ConfirmTradeInterface
import engine.trade.OfferTradeInterface
import engine.trade.TradeItemContainer
import io.luna.game.model.item.shop.BuyPolicy
import io.luna.game.model.item.shop.Currency
import io.luna.game.model.item.shop.RestockPolicy
import io.luna.game.model.item.shop.Shop
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.overlay.AbstractOverlaySet
import org.mockito.Mockito.clearInvocations
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockStatic
import org.mockito.Mockito.verify
import org.mockito.Mockito.never
import org.mockito.Mockito.`when`
import java.nio.file.Path

/**
 * When a bot sells on the Grand Exchange, what it offers there and for how much.
 *
 * @author cbartram
 */
internal class BotExchangeSellingTest {

    companion object {
        private const val GRIMY_RANARR = 207
        private const val SNAPE_GRASS = 231
        private const val EMPTY_VIAL = 229
        private const val EMPTY_BUCKET = 1925
        private const val WATER_VIAL = 227
        private const val UNFINISHED = 99
        private const val POTION = 139
        private val herbalist = (0..1_000).map { "herbalist$it" }.first(BotHerbalist::chosen)

        @JvmStatic
        @BeforeAll
        fun items() {
            // What a bot keeps for itself includes its equipment.
            InventoryProductionFixtures.initializeCombat()
            Items.initialize()
            // The confirmation of a trade by hand is a window, which is looked up when it is made.
            for (id in listOf(3443, 3213)) {
                if (WidgetDefinition.ALL.get(id).isEmpty) {
                    val definition = mock(WidgetDefinition::class.java)
                    `when`(definition.id()).thenReturn(id)
                    WidgetDefinition.ALL.storeDefinition(definition)
                }
            }
        }

        @JvmStatic
        @AfterAll
        fun removeItems() = Items.close()
    }

    @TempDir
    lateinit var folder: Path

    private lateinit var server: ExchangeWorld

    /** Surplus is priced through the world of the scripts, and offers through the world of the bot. */
    private val economy = mock(WorldEconomy::class.java)
    private val originalEconomy = world.economy

    @AfterEach
    fun restoreEconomy() {
        `when`(world.economy).thenReturn(originalEconomy)
    }

    /** Runs [check] as with a cache that has the screens, which the published one does not. */
    private fun withScreens(check: () -> Unit) {
        server = ExchangeWorld(folder)
        mockStatic(ImportedWidgets::class.java, CALLS_REAL_METHODS).use { widgets ->
            widgets.`when`<Boolean> { ImportedWidgets.isInCache(ExchangeOffersInterface.SCREEN) }.thenReturn(true)
            widgets.`when`<Boolean> { ImportedWidgets.isInCache(ExchangeOffersInterface.ITEMS) }.thenReturn(true)
            check()
        }
    }

    private fun bot(vararg bank: Item, name: String = "alice", guide: Long = 40L): Bot {
        val bot = server.create(name, emptyList())
        `when`(bot.isBot).thenReturn(true)
        `when`(bot.usernameHash).thenReturn(name.hashCode().toLong())
        `when`(economy.getPrice(anyInt())).thenReturn(guide)
        `when`(economy.getRealPrice(anyInt())).thenReturn(guide.toDouble())
        `when`(economy.peekPrice(anyInt())).thenReturn(guide)
        `when`(world.economy).thenReturn(economy)
        `when`(server.world.economy).thenReturn(economy)
        // No logout is pending.
        `when`(bot.world.botManager.scheduleService.getLogoutRequest(anyLong())).thenReturn(null)
        InventoryProductionFixtures.bank(bot, *bank)
        return bot
    }

    private fun sell(bot: Bot, id: Int, quantity: Int) {
        // An offer takes what it sells from the inventory, where notes stand for logs.
        InventoryProductionFixtures.inventory(bot, Item(if (id == LOGS) LOGS_NOTE else id, quantity))
        val session = server.service.open(bot)
        session.setUp(OfferType.SELL)
        session.itemId = id
        session.quantity = quantity
        session.price = 1_000
        assertTrue(session.confirm() is ExchangeResult.Placed)
        session.close()
        server.settle()
    }

    private fun lots(bot: Bot, minimum: Int = 100) = BotExchangeSelling.lots(bot, minimum)

    private var clock = 100 * 60 * 60_000L

    /** Asks for a visit, a minute after the last time that this test asked. */
    private fun plan(bot: Bot, share: Double = 1.0, roll: Double = 0.0): List<BotExchangeSelling.Lot> {
        clock += 60_000L
        return BotExchangeSelling.plan(bot, clock, { share }, { roll }, { 0.0 }).sales
    }

    @Test
    fun aBotWithSpareLogsOffersAllOfThemNearTheGuidePrice() = withScreens {
        val bot = bot(Item(LOGS, 500))

        val lot = lots(bot).single()

        assertEquals(LOGS, lot.itemId)
        assertEquals(500, lot.quantity)
        assertEquals(500, lot.spare)
        assertTrue(lot.price in 38..42, "price ${lot.price}")
        assertEquals(lot, lots(bot).single(), "the price of a bot stays the same")
        assertEquals(listOf(LOGS), plan(bot).map { it.itemId })
    }

    @Test
    fun notAllBotsAskTheSamePrice() = withScreens {
        val prices = (1..40).map { BotExchangeSelling.askingPrice(bot(name = "seller$it", guide = 1_000L), LOGS) }

        assertTrue(prices.all { it in 950..1_050 }, "$prices")
        assertTrue(prices.toSet().size > 5, "$prices")
    }

    @Test
    fun theMostValuableLotsComeFirstAndNoneIsBelowTheMinimum() = withScreens {
        val bot = bot(Item(LOGS, 2), Item(FEATHER, 1_000), Item(COINS, 50_000))

        assertEquals(listOf(FEATHER), lots(bot, minimum = 100).map { it.itemId })
        assertEquals(listOf(FEATHER, LOGS), lots(bot, minimum = 1).map { it.itemId })
    }

    @Test
    fun aHerbalistKeepsWhatItsNextStepNeeds() = withScreens {
        val bot = bot(Item(GRIMY_RANARR, 5), Item(SNAPE_GRASS, 5), Item(LOGS, 500), name = herbalist)
        val level = bot.skill(Skill.HERBLORE)
        `when`(level.staticLevel).thenReturn(40)
        `when`(level.level).thenReturn(40)
        `when`(level.experience).thenReturn(SkillSet.experienceForLevel(40).toDouble())
        `when`(bot.skills.getSkill(Skill.HERBLORE)).thenReturn(level)
        `when`(bot.preferences.skills).thenReturn(setOf(Skill.HERBLORE))
        `when`(bot.preferences.isSkiller).thenReturn(true)
        `when`(bot.preferences.activities).thenReturn(mapOf(BotActivity.TRAINING_SKILLS to 1.0))
        assertEquals(40, bot.herblore.staticLevel)
        assertTrue(BotHerbalist.reserves(bot).keys.containsAll(listOf(GRIMY_RANARR, SNAPE_GRASS)))

        assertEquals(listOf(LOGS), lots(bot, minimum = 1).map { it.itemId })
    }

    @Test
    fun aBotWithFullSlotsDoesNotGo() = withScreens {
        val bot = bot(Item(LOGS, 500), Item(FEATHER, 800))
        repeat(7) { sell(bot, FEATHER, 100) }
        assertEquals(1, BotExchangeSelling.freeSlots(bot))
        assertEquals(listOf(LOGS), lots(bot).map { it.itemId })

        sell(bot, FEATHER, 100)

        assertEquals(0, BotExchangeSelling.freeSlots(bot))
        assertTrue(lots(bot).isEmpty())
        assertTrue(plan(bot).isEmpty())
    }

    @Test
    fun anItemThatIsAlreadyOfferedWaitsForThatOffer() = withScreens {
        val bot = bot(Item(LOGS, 500), Item(FEATHER, 800))
        sell(bot, LOGS, 100)

        assertEquals(listOf(FEATHER), lots(bot).map { it.itemId })
    }

    @Test
    fun theShareDecidesWhichSellingVisitsGoToTheExchange() = withScreens {
        val bot = bot(Item(LOGS, 500))

        assertTrue(plan(bot, share = 0.0).isEmpty())
        assertTrue(plan(bot, share = 0.5, roll = 0.5).isEmpty())
        assertFalse(plan(bot, share = 0.5, roll = 0.49).isEmpty())
        assertFalse(plan(bot, share = 1.0, roll = 0.999).isEmpty())
    }

    @Test
    fun botsDoNotAllSetOffTogetherAndOnlyAVisitThatStartsCountsForIt() = withScreens {
        val first = bot(Item(LOGS, 500), name = "first")
        val second = bot(Item(LOGS, 500), name = "second")
        fun goes(bot: Bot, now: Long) = BotExchangeSelling.plan(bot, now, { 1.0 }, { 0.0 }).isNotEmpty()

        assertTrue(goes(first, 1_000L))
        // Lots that are only planned hold nobody back.
        assertTrue(goes(second, 1_000L))
        BotExchangeSelling.claimStart(first, 1_000L)

        assertFalse(goes(second, 1_999L))
        assertTrue(goes(second, 2_000L))
    }

    @Test
    fun anErrandThatMeetsAnotherStartIsNotTakenForNothingToSell() = withScreens {
        val bot = bot(Item(LOGS, 500))
        `when`(bot.usernameHash).thenReturn(0L)
        fun goes(now: Long) = BotExchangeSelling.errand(bot, now, { 1.0 }, { 0.0 }).isNotEmpty()
        assertFalse(goes(1_000L - 30 * 60_000L))
        BotExchangeSelling.claimStart(bot, 30 * 60_000L)

        assertFalse(goes(30 * 60_000L))
        assertTrue(goes(30 * 60_000L + 1_000L))
    }

    @Test
    fun noErrandBeginsShortlyBeforeALogout() = withScreens {
        val bot = bot(Item(LOGS, 500))
        val now = 100 * 60 * 60_000L
        BotExchangeSelling.errand(bot, now - 40 * 60_000L, { 1.0 }, { 0.0 })
        val schedule = mock(BotScheduleService::class.java)
        `when`(bot.world.botManager.scheduleService).thenReturn(schedule)
        `when`(schedule.getLogoutRequest(bot.usernameHash)).thenReturn(Instant.ofEpochMilli(now + 9 * 60_000L))

        assertTrue(BotExchangeSelling.errand(bot, now, { 1.0 }, { 0.0 }).isEmpty())
        `when`(schedule.getLogoutRequest(bot.usernameHash)).thenReturn(Instant.ofEpochMilli(now + 11 * 60_000L))
        assertFalse(BotExchangeSelling.errand(bot, now, { 1.0 }, { 0.0 }).isEmpty())
    }

    @Test
    fun aShareThatIsNoNumberLetsNoVisitGo() = withScreens {
        val bot = bot(Item(LOGS, 500))

        assertTrue(plan(bot, share = Double.NaN).isEmpty())
        assertTrue(BotExchangeSelling.errand(bot, clock, { Double.NaN }, { 0.0 }).isEmpty())
    }

    @Test
    fun settingsOutOfRangeAreRefused() {
        fun create(share: Double, minimum: Int) = ExchangeService.create(
            ExchangeSettings(enabled = true, botShare = share, botMinOffer = minimum),
            ExchangeDisk.Nowhere) { 0L }
        for (share in listOf(-0.1, 1.1, Double.NaN)) {
            assertThrows(IllegalArgumentException::class.java) { create(share, 100) }
        }
        assertThrows(IllegalArgumentException::class.java) { create(0.5, 0) }
        assertNotNull(create(0.0, 1))
        assertNotNull(create(1.0, 100))

        fun buying(share: Double) = ExchangeService.create(ExchangeSettings(enabled = true, botBuyShare = share),
            ExchangeDisk.Nowhere) { 0L }
        for (share in listOf(-0.1, 1.1, Double.NaN)) {
            assertThrows(IllegalArgumentException::class.java) { buying(share) }
        }
        assertNotNull(buying(0.0))
        assertNotNull(buying(1.0))
    }

    @Test
    fun aBotThatIsShortOfCoinsSellsForCoinsAtOnce() = withScreens {
        val rich = bot(Item(LOGS, 500), Item(COINS, 100_000), name = "rich")
        val broke = bot(Item(LOGS, 500), name = "broke")
        // Half of the selling visits go to the exchange.
        fun visits(bot: Bot) = (1..100).map {
            MerchantingCoordinator.getSellingScript(bot)
        }.filterIsInstance<ExchangeVisitBotScript>().size

        assertTrue(visits(rich) > 0)
        assertEquals(0, visits(broke))
    }

    @Test
    fun theCoordinatorSendsNoBrokeBotOnAnErrand() = withScreens {
        // Each is due at once, and goes with the chance of the share.
        fun goes(name: String, coins: Int): Boolean {
            val bot = bot(Item(LOGS, 500), Item(COINS, coins), name = name)
            `when`(bot.usernameHash).thenReturn(0L)
            return MerchantingCoordinator.exchangeErrand(bot) != null
        }

        assertTrue((1..40).none { goes("broke$it", 0) })
        assertTrue((1..40).any { goes("rich$it", 100_000) })
    }

    @Test
    fun whatIsRetainedAndKeptIsHeldBackOnceAndNotTwice() = withScreens {
        val bot = bot(Item(LOGS, 500))
        BotTradeIntentions.recordStockTarget(bot, LOGS, 200)
        `when`(bot.preferences.temporaryWantedItems).thenAnswer { wantsLogs(150) }
        assertEquals(300, lots(bot).single().quantity)

        `when`(bot.preferences.temporaryWantedItems).thenAnswer { wantsLogs(350) }
        assertEquals(150, lots(bot).single().quantity)
    }

    private fun wantsLogs(target: Int) = Iterators.unmodifiableIterator(listOf(WantedItemDefinition(LOGS, -1, target,
        -1, -1, WantedItemDefinition.WantedItemPriority.HIGH, ImmutableSet.of())).iterator())

    /** A potion in two stages: the herb and the water, then the secondary. */
    private fun potionPlan(): ProductionPlan {
        val unfinished = ProductionRecipe("unf", Skill.HERBLORE, 38, mapOf(GRIMY_RANARR to 1, WATER_VIAL to 1),
            emptySet(), mapOf(UNFINISHED to 1), 1.0)
        val finished = ProductionRecipe("potion", Skill.HERBLORE, 38, mapOf(UNFINISHED to 1, SNAPE_GRASS to 1),
            emptySet(), mapOf(POTION to 1), 1.0)
        val prices = listOf(GRIMY_RANARR, WATER_VIAL, UNFINISHED, SNAPE_GRASS).associateWith { 100L }
        return ProductionPlan(unfinished, true, 10, 100_000L, prices, System.currentTimeMillis() + 60 * 60_000L,
            continuationRecipes = listOf(finished))
    }

    private val potionGoods = setOf(GRIMY_RANARR, WATER_VIAL, UNFINISHED, SNAPE_GRASS)

    @Test
    fun theMaterialsOfAProductionPlanAndWhatLiesBetweenStay() = withScreens {
        val bot = bot()
        val plan = potionPlan()
        BotTradeIntentions.recordProductionPlan(bot, plan)
        assertEquals(potionGoods, BotTradeIntentions.productionGoods(bot))
        val since = System.currentTimeMillis() - 60_000L

        BotTradeIntentions.clearProductionPlan(bot, plan)

        assertTrue(BotTradeIntentions.productionGoods(bot).isEmpty())
        assertEquals(potionGoods, BotTradeIntentions.lapsedWants(bot, since))
    }

    @Test
    fun aPlanThatIsReplacedHasLapsed() = withScreens {
        val bot = bot()
        BotTradeIntentions.recordProductionPlan(bot, potionPlan())
        val since = System.currentTimeMillis() - 60_000L

        BotTradeIntentions.recordProductionPlan(bot, potionPlan())

        assertEquals(potionGoods, BotTradeIntentions.lapsedWants(bot, since))
    }

    @Test
    fun noPlanLapsesWhileTheExchangeIsClosed() = withScreens {
        server.service.isEnabled = false
        val bot = bot()
        val plan = potionPlan()
        BotTradeIntentions.recordProductionPlan(bot, plan)
        BotTradeIntentions.clearProductionPlan(bot, plan)

        assertTrue(BotTradeIntentions.lapsedWants(bot, 0L).isEmpty())
    }

    /** A bot that has bought feathers from a shop. */
    private fun shopper(): Bot {
        val bot = bot()
        InventoryProductionFixtures.inventory(bot, Item(COINS, 10_000))
        val shop = Shop(server.world, "Feathers", RestockPolicy.DEFAULT, BuyPolicy.ALL, Currency.COINS)
        check(shop.items.add(Item(FEATHER, 500)))
        `when`(bot.actionHandler.shop.canTradeWith(shop)).thenReturn(true)
        assertTrue(shop.buy(bot, 0, 10))
        return bot
    }

    @Test
    fun whatABotBuysInAShopIsRemembered() = withScreens {
        assertEquals(setOf(FEATHER), BotExchangeKeep.recentlyBought(shopper()))
    }

    @Test
    fun aShopPurchaseIsNotRememberedWhileTheExchangeIsClosed() = withScreens {
        server.service.isEnabled = false

        assertTrue(BotExchangeKeep.recentlyBought(shopper()).isEmpty())
    }

    /** A trade by hand: [buyer] gets feathers, and pays coins to another bot. */
    private fun trade(buyer: Bot) {
        val seller = bot(name = "seller")
        InventoryProductionFixtures.inventory(buyer, Item(COINS, 100))
        InventoryProductionFixtures.inventory(seller, Item(FEATHER, 10))
        fun side(plr: Bot, other: Bot, give: Item): ConfirmTradeInterface {
            val offer = mock(OfferTradeInterface::class.java, RETURNS_DEEP_STUBS)
            val items = TradeItemContainer()
            items.add(give)
            `when`(offer.other).thenReturn(other)
            `when`(offer.items).thenReturn(items)
            `when`(offer.nativeTradeAllowed()).thenReturn(true)
            // The other side looks at the screen of this one.
            val screen = ConfirmTradeInterface(offer)
            val overlays = plr.overlays
            doReturn(screen).`when`(overlays).getOverlay(ConfirmTradeInterface::class.java)
            return screen
        }
        for (plr in listOf(buyer, seller)) {
            val overlays = spy(AbstractOverlaySet(plr))
            `when`(plr.overlays).thenReturn(overlays)
        }
        val mine = side(buyer, seller, Item(COINS, 100))
        val theirs = side(seller, buyer, Item(FEATHER, 10))
        theirs.accept(seller)
        mine.accept(buyer)
        assertTrue(mine.completed)
    }

    @Test
    fun whatABotGetsInATradeIsRemembered() = withScreens {
        val bot = bot()

        trade(bot)

        assertEquals(setOf(FEATHER), BotExchangeKeep.recentlyBought(bot))
    }

    @Test
    fun aTradeIsNotRememberedWhileTheExchangeIsClosed() = withScreens {
        server.service.isEnabled = false
        val bot = bot()

        trade(bot)

        assertTrue(BotExchangeKeep.recentlyBought(bot).isEmpty())
    }

    @Test
    fun nothingIsRememberedForARealPlayer() = withScreens {
        val player = mock(Player::class.java)

        BotExchangeKeep.bought(player, LOGS)
        BotExchangeKeep.received(player, listOf(Item(LOGS), null))

        verifyNoInteractions(player)
    }

    @Test
    fun emptyVialsAndBucketsAreAStepInBetweenAndStay() = withScreens {
        val bot = bot(Item(EMPTY_VIAL, 500), Item(EMPTY_BUCKET, 500), Item(LOGS, 500))

        assertEquals(listOf(LOGS), lots(bot, minimum = 1).map { it.itemId })
    }

    @Test
    fun whatABotWantsForNowStays() = withScreens {
        val bot = bot(Item(LOGS, 500))
        `when`(bot.preferences.temporaryWantedItems).thenAnswer {
            Iterators.unmodifiableIterator(listOf(WantedItemDefinition(LOGS, -1, 200, -1, -1,
                WantedItemDefinition.WantedItemPriority.HIGH, ImmutableSet.of())).iterator())
        }

        assertEquals(300, lots(bot).single().quantity)
    }

    @Test
    fun whatAnActivityWantedAMomentAgoStays() = withScreens {
        val bot = bot(Item(LOGS, 500))
        val now = System.currentTimeMillis()
        // The need of an activity, which ran out before now.
        BotTradeIntentions.recordStockTarget(bot, LOGS, 400, now - 3 * 60 * 60_000L)

        assertTrue(lots(bot).isEmpty())
        assertTrue(LOGS in BotTradeIntentions.lapsedWants(bot, now - 60_000L))
        assertTrue(BotTradeIntentions.lapsedWants(bot, now + 60_000L).isEmpty())
        assertEquals(500, lots(bot).single().quantity)
    }

    @Test
    fun whatABotBoughtItselfStaysForSomeHours() = withScreens {
        val bot = bot(Item(LOGS, 500), Item(FEATHER, 800))
        val now = System.currentTimeMillis()

        BotExchangeKeep.bought(bot, LOGS_NOTE, now)

        assertEquals(listOf(FEATHER), lots(bot).map { it.itemId })
        assertTrue(BotExchangeKeep.recentlyBought(bot, now + 5 * 60 * 60_000L).isEmpty())
    }

    @Test
    fun nothingIsRememberedWhileTheExchangeIsClosed() = withScreens {
        server.service.isEnabled = false
        val bot = bot(Item(LOGS, 500))

        BotExchangeKeep.bought(bot, LOGS)
        BotTradeIntentions.recordStockTarget(bot, LOGS, 400, System.currentTimeMillis() - 3 * 60 * 60_000L)
        BotTradeIntentions.supplyDemandIds(bot)
        BotExchangeGoods.settle(bot)

        val saved = bot.attributes().save().keys
        assertTrue(saved.none { it.startsWith("bot_exchange") }, "$saved")
        assertTrue(BotTradeIntentions.lapsedWants(bot, 0L).isEmpty())
    }

    @Test
    fun aVisitIsNotTriedAgainAtOnce() = withScreens {
        val bot = bot(Item(LOGS, 500))
        val now = 200 * 60 * 60_000L
        assertFalse(plan(bot).isEmpty())

        BotExchangeSelling.visiting(bot, now)

        assertTrue(BotExchangeSelling.plan(bot, now + 29 * 60_000L, { 1.0 }, { 0.0 }).isEmpty())
        assertFalse(BotExchangeSelling.plan(bot, now + 60 * 60_000L, { 1.0 }, { 0.0 }).isEmpty())
    }

    @Test
    fun aBotAlsoGoesByItselfAndNotTheMomentItStarts() = withScreens {
        val bot = bot(Item(LOGS, 500))
        `when`(bot.usernameHash).thenReturn(3 * 60_000L)
        fun goes(minutes: Int, roll: Double = 0.0) =
            BotExchangeSelling.errand(bot, 1_000L + minutes * 60_000L, { 0.5 }, { roll }).isNotEmpty()

        assertFalse(goes(0))
        assertFalse(goes(2))
        assertFalse(goes(3, roll = 0.9))
        assertFalse(goes(22))
        assertTrue(goes(23))
        assertFalse(goes(24))
    }

    @Test
    fun aMerchantKeepsItsStockForItsOwnTrading() = withScreens {
        val bot = bot(Item(LOGS_NOTE, 500))
        `when`(bot.preferences.isMerchant).thenReturn(true)

        assertTrue(plan(bot).isEmpty())
        // The same bank has lots for a bot that is no merchant.
        `when`(bot.preferences.isMerchant).thenReturn(false)
        assertEquals(listOf(LOGS), plan(bot).map { it.itemId })
    }

    @Test
    fun nothingIsAskedOrDrawnWhileTheExchangeIsClosed() = withScreens {
        server.service.isEnabled = false
        val bot = bot(Item(LOGS, 500))
        var asked = 0
        clearInvocations(bot)

        repeat(3) {
            val lots = BotExchangeSelling.plan(bot, it * 60 * 60_000L, { asked++; 1.0 }, { asked++; 0.0 })
            assertTrue(lots.isEmpty())
            assertTrue(BotExchangeSelling.errand(bot, it * 60 * 60_000L, { asked++; 1.0 }, { asked++; 0.0 }).isEmpty())
        }

        assertEquals(0, asked)
        verify(bot, never()).attributes()
        verify(bot, never()).preferences
        verify(bot, never()).bank
    }
}
