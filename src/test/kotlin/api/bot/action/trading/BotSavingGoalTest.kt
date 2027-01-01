package api.bot.action.trading

import io.luna.game.model.def.WantedItemDefinition.WantedItemPriority
import io.luna.game.model.def.WantedItemDefinition
import engine.exchange.OfferType
import engine.exchange.ExchangeResult
import api.bot.script.InventoryProductionFixtures
import api.predef.world
import engine.bot.gear.BotGearProgression
import engine.exchange.ExchangeOffersInterface
import game.bot.scripts.trading.ObtainGearBotScript
import engine.exchange.ExchangeWorld
import engine.exchange.Items
import engine.exchange.Items.COINS
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.item.Item
import io.luna.game.model.item.economy.WorldEconomy
import io.luna.game.model.item.shop.BuyPolicy
import io.luna.game.model.item.shop.Currency
import io.luna.game.model.item.shop.RestockPolicy
import io.luna.game.model.item.shop.Shop
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.attr.AttributeMap
import io.luna.game.model.mob.bot.Bot
import io.luna.util.parser.impl.ImportedWidgets
import game.bot.scripts.LogoutBotScript
import game.bot.scripts.NpcCombatScript
import io.luna.game.model.mob.bot.script.BotScriptManager
import io.luna.game.model.mob.bot.script.BotScriptStack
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
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.ArgumentMatchers.anyLong
import org.mockito.Mockito.CALLS_REAL_METHODS
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockStatic
import org.mockito.Mockito.`when`
import java.nio.file.Path

/**
 * What a bot saves for, the money that it gets for it, and the gear that it keeps.
 *
 * @author cbartram
 */
internal class BotSavingGoalTest {

    companion object {
        private const val PLATEBODY = 1127
        private const val ADAMANT_PLATEBODY = 1123
        private const val PLATEBODY_PRICE = 84_500L
        private const val RUNE_SCIMITAR = 1333
        private const val ADAMANT_SCIMITAR = 1331
        private const val DRAGON_DAGGER = 1215
        private const val RUNE_2H = 1319
        private const val ANTI_DRAGON_SHIELD = 1540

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
    private val shops = ArrayList<Shop>()
    private val values = HashMap<Int, Int>()

    @AfterEach
    fun restore() {
        values.forEach { (id, value) -> worth(id, value) }
        `when`(world.economy).thenReturn(originalEconomy)
    }

    private fun withScreens(check: () -> Unit) {
        server = ExchangeWorld(folder)
        mockStatic(ImportedWidgets::class.java, CALLS_REAL_METHODS).use { widgets ->
            widgets.`when`<Boolean> { ImportedWidgets.isInCache(ExchangeOffersInterface.SCREEN) }.thenReturn(true)
            widgets.`when`<Boolean> { ImportedWidgets.isInCache(ExchangeOffersInterface.ITEMS) }.thenReturn(true)
            check()
        }
    }

    private fun bot(coins: Int = 100_000, name: String = "alice", level: Int = 60): Bot {
        val bot = server.create(name, emptyList())
        `when`(bot.isBot).thenReturn(true)
        `when`(bot.usernameHash).thenReturn(name.hashCode().toLong())
        `when`(economy.getPrice(anyInt())).thenReturn(40L)
        `when`(economy.peekPrice(anyInt())).thenReturn(40L)
        `when`(world.economy).thenReturn(economy)
        `when`(server.world.economy).thenReturn(economy)
        `when`(server.world.shops.values()).thenReturn(shops)
        `when`(bot.world.botManager.scheduleService.getLogoutRequest(anyLong())).thenReturn(null)
        for (id in listOf(Skill.ATTACK, Skill.STRENGTH, Skill.DEFENCE, Skill.HITPOINTS)) {
            `when`(bot.skill(id).level).thenReturn(level)
            `when`(bot.skill(id).staticLevel).thenReturn(level)
        }
        if (coins > 0) InventoryProductionFixtures.bank(bot, Item(COINS, coins))
        // Every shop of these tests has a route, which the real planner would need the map for.
        for (shop in shops) `when`(bot.actionHandler.shop.routed(shop)).thenReturn(true)
        return bot
    }

    private fun worth(id: Int, value: Int) {
        val field = ItemDefinition::class.java.getDeclaredField("value").apply { isAccessible = true }
        values.putIfAbsent(id, field.getInt(ItemDefinition.ALL.retrieve(id)))
        field.setInt(ItemDefinition.ALL.retrieve(id), value)
    }

    private fun stock(id: Int, value: Int) {
        worth(id, value)
        val shop = Shop(server.world, "Shop $id", RestockPolicy.DEFAULT, BuyPolicy.ALL, Currency.COINS)
        check(shop.items.add(Item(id, 10)))
        val seller = mock(Npc::class.java)
        `when`(seller.id).thenReturn(522)
        shop.registerNpcSeller(Shop.NpcSeller(seller.id, 2, null, null))
        shops += shop
    }

    private fun later(reviews: Int = 1) = System.currentTimeMillis() + reviews * (BotSavingGoal.REVIEW_MILLIS + 1000)

    @Test
    fun aBotThatCannotAffordABodySavesForIt() = withScreens {
        stock(PLATEBODY, 84_500)
        val bot = bot()
        assertTrue(BotGearDemand.equipmentAllowance(bot) < PLATEBODY_PRICE)
        val goal = BotSavingGoal.review(bot)
        assertEquals(PLATEBODY, goal?.itemId)
        assertEquals(PLATEBODY_PRICE, goal?.price)
    }

    @Test
    fun theGoalMayUseAllCoinsButTheReserve() = withScreens {
        stock(PLATEBODY, 84_500)
        val bot = bot()
        BotSavingGoal.review(bot)
        assertEquals(90_000L, BotSavingGoal.funds(bot))
        assertEquals(90_000L, BotSavingGoal.spendingLimit(bot, PLATEBODY))
        assertEquals(0L, BotSavingGoal.spendingLimit(bot, RUNE_SCIMITAR))
        assertEquals(90_000L, BotGearDemand.priceCeiling(bot, PLATEBODY))
        val byHand = BotTradeManager.computeBudgetedCoinOffer(bot, BotTradePurpose.BUY, PLATEBODY)
        val atDesk = BotTradeManager.computeBudgetedCoinOffer(bot, BotTradePurpose.BUY, PLATEBODY, goal = false)
        val other = BotTradeManager.computeBudgetedCoinOffer(bot, BotTradePurpose.BUY, RUNE_SCIMITAR)
        assertTrue(atDesk!!.item.amount <= other!!.item.amount)
        assertTrue(byHand!!.item.amount >= other.item.amount)
        assertTrue(BotSavingGoal.delays(bot, RUNE_SCIMITAR, 15_000L))
        assertFalse(BotSavingGoal.delays(bot, RUNE_SCIMITAR, 500L))
        assertFalse(BotSavingGoal.delays(bot, PLATEBODY, PLATEBODY_PRICE))
        assertTrue(PLATEBODY in BotTradeIntentions.generatedEquipmentTargets(bot))
        assertNotNull(BotGearProgression.activityErrand(bot))
    }

    @Test
    fun aPoorBotHasAReasonToEarnUntilItCanPay() = withScreens {
        stock(PLATEBODY, 84_500)
        val bot = bot(coins = 30_000)
        assertNotNull(BotSavingGoal.review(bot))
        assertTrue(BotSavingGoal.unaffordable(bot))
        InventoryProductionFixtures.bank(bot, Item(COINS, 70_000))
        assertFalse(BotSavingGoal.unaffordable(bot))
    }

    @Test
    fun aGoalTakesNothingFromBuyOffers() = withScreens {
        stock(PLATEBODY, 84_500)
        val bot = bot(coins = 30_000)
        val before = BotExchangeBuying.budget(bot, 0.5)
        assertNotNull(BotSavingGoal.review(bot))
        assertTrue(BotSavingGoal.unaffordable(bot))
        assertEquals(before, BotExchangeBuying.budget(bot, 0.5))
        assertTrue(before > 0L, "$before")
        assertFalse(BotGearDemand.needsFunding(bot))
    }

    @Test
    fun aBotThatCanPayGoesToBuyWhateverItWouldDoNext() = withScreens {
        stock(PLATEBODY, 84_500)
        val bot = bot()
        assertNotNull(BotGearProgression.goalErrand(bot))
        // The cooldown of the errand holds for the next one.
        assertNull(BotGearProgression.goalErrand(bot))
        assertNull(BotGearProgression.goalErrand(bot(coins = 30_000, name = "bob")))
    }

    @Test
    fun aBankStopOfALongSessionSendsTheBotToItsGoal() = withScreens {
        stock(PLATEBODY, 84_500)
        val bot = bot()
        val stack = BotScriptStack(bot, mock(BotScriptManager::class.java))
        `when`(bot.scriptStack).thenReturn(stack)
        val session = mock(LogoutBotScript::class.java)
        stack.push(session)
        // A script that is not at the head is paused, and leaves the errand to the one that runs.
        assertFalse(BotGearProgression.goalStop(bot, mock(LogoutBotScript::class.java)))
        assertTrue(BotGearProgression.goalStop(bot, session))
        assertTrue(stack.scripts.first() is ObtainGearBotScript)
        assertEquals(session, stack.scripts.last())
        // A member of a boss party stays with it.
        val party = BotScriptStack(bot, mock(BotScriptManager::class.java))
        `when`(bot.scriptStack).thenReturn(party)
        val fight = mock(NpcCombatScript::class.java)
        `when`(fight.groupBoss).thenReturn(true)
        party.push(fight)
        assertFalse(BotGearProgression.goalStop(bot, fight))
        `when`(bot.scriptStack).thenReturn(stack)
        // Nothing is queued on top of an errand.
        assertFalse(BotGearProgression.goalStop(bot, stack.scripts.first()))
        assertEquals(2, stack.size())
    }

    @Test
    fun aBotThatMayNotUseTheExchangeHasNoGoal() {
        // Without the mocked screens the cache holds none, so the exchange is closed to the bot.
        server = ExchangeWorld(folder)
        stock(PLATEBODY, 84_500)
        val bot = bot()
        assertNull(BotSavingGoal.review(bot))
        assertNull(BotGearProgression.goalErrand(bot))
        assertFalse(BotSavingGoal.unaffordable(bot))
    }

    @Test
    fun noGoalPointsToASellerWithoutARoute() = withScreens {
        stock(PLATEBODY, 84_500)
        val bot = bot()
        for (shop in shops) `when`(bot.actionHandler.shop.routed(shop)).thenReturn(false)
        assertNull(BotSavingGoal.review(bot))
        assertNull(BotGearProgression.goalErrand(bot))
    }

    @Test
    fun theGoalSurvivesANewLogin() = withScreens {
        stock(PLATEBODY, 84_500)
        val bot = bot()
        BotSavingGoal.review(bot)
        val saved = bot.attributes().save()
        val again = bot(coins = 100_000, name = "bob")
        `when`(again.attributes()).thenReturn(AttributeMap().apply { load(saved) })
        assertEquals(BotSavingGoal.current(bot), BotSavingGoal.current(again))
    }

    @Test
    fun theGoalEndsWhenThePieceIsOwned() = withScreens {
        stock(PLATEBODY, 84_500)
        val bot = bot()
        BotSavingGoal.review(bot)
        InventoryProductionFixtures.bank(bot, Item(PLATEBODY))
        assertNull(BotSavingGoal.current(bot))
        assertNull(BotSavingGoal.review(bot))
    }

    @Test
    fun theGoalEndsWhenNobodySellsThePieceAnyMore() = withScreens {
        stock(PLATEBODY, 84_500)
        val bot = bot()
        BotSavingGoal.review(bot)
        shops.clear()
        `when`(bot.world.currentTick).thenReturn(1000L)
        assertNotNull(BotSavingGoal.review(bot, later(1)))
        assertNotNull(BotSavingGoal.review(bot, later(2)))
        assertNull(BotSavingGoal.review(bot, later(3)))
    }

    @Test
    fun aPieceThatTheBotCanPayForAndNeverGetsIsGivenUp() = withScreens {
        stock(PLATEBODY, 84_500)
        val bot = bot()
        BotSavingGoal.review(bot)
        for (review in 1..35) assertNotNull(BotSavingGoal.review(bot, later(review)))
        assertNull(BotSavingGoal.review(bot, later(36)))
    }

    @Test
    fun aSkillerSavesForNothing() = withScreens {
        stock(PLATEBODY, 84_500)
        val bot = bot()
        `when`(bot.preferences.isSkiller).thenReturn(true)
        assertNull(BotSavingGoal.review(bot))
        assertTrue(BotGearProgression.activityErrand(bot) == null)
    }

    @Test
    fun aPieceWithinTheBudgetComesBeforeADearerOne() = withScreens {
        stock(PLATEBODY, 84_500)
        stock(RUNE_SCIMITAR, 100)
        val bot = bot()
        val goal = BotSavingGoal.review(bot)
        assertEquals(RUNE_SCIMITAR, goal?.itemId)
        // Once it owns that one, the dearer piece is next.
        InventoryProductionFixtures.bank(bot, Item(RUNE_SCIMITAR))
        assertEquals(PLATEBODY, BotSavingGoal.review(bot)?.itemId)
    }

    @Test
    fun aFailedPurchaseIsTriedAgainSoonAndThenLeftAlone() = withScreens {
        val bot = bot()
        BotGearProgression.failedPurchase(bot, PLATEBODY, 0L)
        assertTrue(BotGearProgression.paused(bot, PLATEBODY, 9 * 60_000L))
        assertFalse(BotGearProgression.paused(bot, PLATEBODY, 11 * 60_000L))
        BotGearProgression.failedPurchase(bot, PLATEBODY, 0L)
        assertTrue(BotGearProgression.paused(bot, PLATEBODY, 11 * 60_000L))
    }

    @Test
    fun aBotWithoutABodyThatIsLittleShortBuysAStopgapOnce() = withScreens {
        stock(PLATEBODY, 84_500)
        stock(ADAMANT_PLATEBODY, 8_000)
        val bot = bot(coins = 90_000)
        assertEquals(PLATEBODY, BotSavingGoal.review(bot)?.itemId)
        assertEquals(ADAMANT_PLATEBODY, BotSavingGoal.stopgap(bot)?.itemId)
        // A fifth of the free coins at most, and the goal keeps the rest.
        assertEquals(BotSavingGoal.funds(bot) / 5, BotSavingGoal.spendingLimit(bot, ADAMANT_PLATEBODY))
        assertNotNull(BotGearProgression.goalErrand(bot))

        InventoryProductionFixtures.bank(bot, Item(ADAMANT_PLATEBODY))
        assertEquals(PLATEBODY, BotSavingGoal.review(bot, later(1))?.itemId)
        assertNull(BotSavingGoal.stopgap(bot))
        // The slot gets no second one, also when the first is gone again.
        bot.bank.remove(Item(ADAMANT_PLATEBODY))
        BotSavingGoal.review(bot, later(2))
        assertNull(BotSavingGoal.stopgap(bot))
    }

    @Test
    fun aDearStopgapIsNoStopgap() = withScreens {
        stock(PLATEBODY, 84_500)
        stock(ADAMANT_PLATEBODY, 40_000)
        val bot = bot(coins = 90_000)
        assertEquals(PLATEBODY, BotSavingGoal.review(bot)?.itemId)
        assertNull(BotSavingGoal.stopgap(bot))
        assertNull(BotGearProgression.goalErrand(bot))
    }

    @Test
    fun aGoalWithoutFreeCoinsStillLimitsItsPrice() = withScreens {
        stock(PLATEBODY, 84_500)
        val bot = bot(coins = 0)
        BotSavingGoal.review(bot)
        assertEquals(PLATEBODY, BotSavingGoal.current(bot)?.itemId)
        assertEquals(0L, BotGearDemand.priceCeiling(bot, PLATEBODY))
        assertEquals(Long.MAX_VALUE, BotGearDemand.priceCeiling(bot, RUNE_2H))
    }

    /** The guide price of the platebody, whatever else costs 40 coins. */
    private fun guide(price: Long) {
        `when`(economy.peekPrice(PLATEBODY)).thenReturn(price)
        `when`(economy.getPrice(PLATEBODY)).thenReturn(price)
    }

    /** The offers of a bot that shops for nothing but the platebody. */
    private fun bids(bot: Bot) = BotExchangeBuying.bids(bot, 20, share = 0.5, minimum = 1,
        purchases = { listOf(WantedItemDefinition(PLATEBODY, -1, 1, -1, -1, WantedItemPriority.HIGH,
            WantedItemDefinition.DEFAULT_TAGS)) })

    private fun goalBid(bot: Bot) = bids(bot).single { it.itemId == PLATEBODY }

    private fun offer(bot: Bot, bid: BotExchangeBuying.Bid) {
        BotExchangeBuying.remember(bot, bid)
        val session = server.service.open(bot)
        session.setUp(OfferType.BUY)
        session.itemId = bid.itemId
        session.quantity = bid.quantity
        session.price = bid.price
        assertTrue(session.confirm() is ExchangeResult.Placed)
        session.close()
        server.settle()
    }

    @Test
    fun aGoalPieceIsOfferedForOverTheShareOfOneItemAndOfAllBuyOffers() = withScreens {
        stock(PLATEBODY, 84_500)
        val bot = bot()
        guide(80_000L)
        assertNotNull(BotSavingGoal.review(bot))
        assertEquals(90_000L, BotExchangeBuying.itemLimit(bot, PLATEBODY))

        val bid = goalBid(bot)
        assertTrue(bid.price > 50_000 && bid.price < PLATEBODY_PRICE, "$bid")
        offer(bot, bid)

        server.now += 60_000L
        assertTrue(BotExchangeBuying.endings(bot, false).isEmpty())
        // Supplies get their part of the coins that are left, as without the goal.
        assertEquals((100_000L - bid.price) / 2, BotExchangeBuying.budget(bot, 0.5))
    }

    @Test
    fun anOfferForAPieceThatIsNoGoalAnyMoreComesDownToTheShare() = withScreens {
        stock(PLATEBODY, 84_500)
        val bot = bot()
        guide(80_000L)
        assertNotNull(BotSavingGoal.review(bot))
        offer(bot, goalBid(bot))

        // The goal ends because the shop asks far more than the bot could ever save.
        worth(PLATEBODY, 2_000_000)
        BotSavingGoal.review(bot, later())
        assertNull(BotSavingGoal.current(bot))

        val ending = BotExchangeBuying.endings(bot, false).single()
        assertTrue((ending.bid?.price ?: 0) <= 25_000, "$ending")
    }

    @Test
    fun aStopgapHasItsPartOfTheSavedCoinsEvenBelowTheShareOfOneItem() = withScreens {
        stock(PLATEBODY, 84_500)
        stock(ADAMANT_PLATEBODY, 8_000)
        val bot = bot(coins = 90_000)
        assertNotNull(BotSavingGoal.review(bot))
        assertNotNull(BotSavingGoal.stopgap(bot))

        val limit = BotExchangeBuying.itemLimit(bot, ADAMANT_PLATEBODY)

        assertEquals(BotSavingGoal.funds(bot) / 5, limit)
        assertTrue(limit < 90_000L / 4, "$limit")
    }

    @Test
    fun aGoalWithoutFreeCoinsIsNotOfferedFor() = withScreens {
        stock(PLATEBODY, 84_500)
        val bot = bot(coins = 1_000)
        guide(200L)
        assertNotNull(BotSavingGoal.review(bot))

        assertEquals(0L, BotExchangeBuying.itemLimit(bot, PLATEBODY))
        assertTrue(bids(bot).none { it.itemId == PLATEBODY })
    }

    @Test
    fun aGoalPieceIsNotBidOverTwiceTheGuidePrice() = withScreens {
        stock(PLATEBODY, 84_500)
        val bot = bot()
        guide(80_000L)
        assertNotNull(BotSavingGoal.review(bot))
        offer(bot, goalBid(bot).copy(price = 70_000))
        guide(30_000L)

        assertEquals(60_000, BotExchangeBuying.endings(bot, false).single().bid?.price)
    }

    /** No shop sells the platebody any more, and high alchemy brings next to nothing for it. */
    private fun soldByPlayersAlone() {
        shops.clear()
        worth(PLATEBODY, 100)
    }

    @Test
    fun aGoalThatCoversNoFirstBidIsNotOfferedFor() = withScreens {
        stock(PLATEBODY, 84_500)
        val bot = bot(coins = 22_223)
        assertEquals(PLATEBODY, BotSavingGoal.review(bot)?.itemId)
        soldByPlayersAlone()
        guide(67_000L)
        assertEquals(20_000L, BotExchangeBuying.itemLimit(bot, PLATEBODY))

        assertTrue(bids(bot).none { it.itemId == PLATEBODY })
    }

    @Test
    fun anOpenGoalOfferEndsOnceItCoversNoFirstBid() = withScreens {
        stock(PLATEBODY, 84_500)
        val bot = bot()
        assertNotNull(BotSavingGoal.review(bot))
        soldByPlayersAlone()
        guide(67_000L)
        offer(bot, goalBid(bot))
        assertTrue(BotExchangeBuying.endings(bot, false).isEmpty())

        guide(150_000L)

        val ending = BotExchangeBuying.endings(bot, false).single()
        assertNull(ending.bid, ending.why)
        assertFalse(ending.givesUp)
    }

    @Test
    fun theGoalPieceComesBeforeTwoPiecesThatNobodyTraded() = withScreens {
        stock(PLATEBODY, 84_500)
        val bot = bot()
        guide(80_000L)
        assertNotNull(BotSavingGoal.review(bot))
        val others = listOf(4587, 5662).map { WantedItemDefinition(it, -1, 1, -1, -1, WantedItemPriority.HIGH,
            WantedItemDefinition.DEFAULT_TAGS) }

        val bids = BotExchangeBuying.bids(bot, 20, share = 0.5, minimum = 1, purchases = { others })

        assertEquals(listOf(PLATEBODY, 4587, 5662), bids.map { it.itemId })
    }

    @Test
    fun aRichBotSavesForNothing() = withScreens {
        stock(PLATEBODY, 84_500)
        assertNull(BotSavingGoal.review(bot(coins = 1_000_000)))
    }

    @Test
    fun theErrandAllowsForAPriceThatRoseOnTheWay() {
        assertEquals(92_950L, ObtainGearBotScript.unitCeiling(84_500L, 90_000L * 2))
        assertEquals(90_000L, ObtainGearBotScript.unitCeiling(84_500L, 90_000L))
    }

    @Test
    fun everyPieceGetsATurn() {
        val ids = listOf(PLATEBODY, RUNE_SCIMITAR, ADAMANT_SCIMITAR)
        assertEquals(listOf(ADAMANT_SCIMITAR, RUNE_SCIMITAR, PLATEBODY), BotGearProgression.turns(ids, 0, null))
        assertEquals(listOf(RUNE_SCIMITAR, PLATEBODY, ADAMANT_SCIMITAR),
            BotGearProgression.turns(ids, ADAMANT_SCIMITAR, null))
        assertEquals(listOf(PLATEBODY, ADAMANT_SCIMITAR, RUNE_SCIMITAR),
            BotGearProgression.turns(ids, RUNE_SCIMITAR, null))
        assertEquals(listOf(ADAMANT_SCIMITAR, RUNE_SCIMITAR, PLATEBODY),
            BotGearProgression.turns(ids, PLATEBODY, null))
        assertEquals(PLATEBODY, BotGearProgression.turns(ids, ADAMANT_SCIMITAR, PLATEBODY).first())
        // The goal does not take two turns in a row.
        assertEquals(ADAMANT_SCIMITAR, BotGearProgression.turns(ids, PLATEBODY, PLATEBODY).first())
    }

    @Test
    fun theBestPieceOfEachSlotIsKept() = withScreens {
        val bot = bot(level = 60)
        InventoryProductionFixtures.bank(bot, Item(RUNE_SCIMITAR, 3), Item(ADAMANT_SCIMITAR), Item(DRAGON_DAGGER, 2),
            Item(ANTI_DRAGON_SHIELD, 2), Item(PLATEBODY, 2))
        val kept = BotItemSpare.keptGear(bot)
        assertEquals(1, kept[RUNE_SCIMITAR])
        assertEquals(1, kept[DRAGON_DAGGER])
        assertEquals(1, kept[ANTI_DRAGON_SHIELD])
        assertEquals(1, kept[PLATEBODY])
        assertNull(kept[ADAMANT_SCIMITAR])
    }

    @Test
    fun aTwoHandedWeaponDoesNotCostTheOneHandedOne() = withScreens {
        val bot = bot(level = 80)
        InventoryProductionFixtures.bank(bot, Item(RUNE_2H), Item(ADAMANT_SCIMITAR))
        val kept = BotItemSpare.keptGear(bot)
        assertEquals(1, kept[RUNE_2H])
        assertEquals(1, kept[ADAMANT_SCIMITAR])
    }

    @Test
    fun aPieceThatTheBotCanSoonWearIsKept() = withScreens {
        val bot = bot(level = 36)
        InventoryProductionFixtures.bank(bot, Item(RUNE_SCIMITAR), Item(ADAMANT_SCIMITAR))
        assertEquals(1, BotItemSpare.keptGear(bot)[RUNE_SCIMITAR])
        val beginner = bot(name = "bob", level = 20)
        InventoryProductionFixtures.bank(beginner, Item(RUNE_SCIMITAR))
        assertNull(BotItemSpare.keptGear(beginner)[RUNE_SCIMITAR])
    }
}
