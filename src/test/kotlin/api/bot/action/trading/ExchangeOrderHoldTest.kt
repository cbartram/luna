package api.bot.action.trading

import api.bot.script.InventoryProductionFixtures
import api.bot.script.BotScript
import engine.exchange.Items.COINS
import api.predef.*
import engine.bot.coordinator.skill.NativeProductionOpportunities
import game.bot.scripts.ExchangeVisitBotScript
import game.content.bankPin.bankPin
import io.luna.util.RandomUtils
import java.time.Instant
import kotlin.time.Duration.Companion.minutes
import org.mockito.Mockito.anyLong
import org.mockito.Mockito.anyMap
import engine.bot.coordinator.GoldAcquisitionCoordinator
import engine.bot.coordinator.MerchantWork
import engine.exchange.Items.LOGS
import engine.exchange.OfferType
import game.bot.scripts.trading.NativeProductionSaleScript
import io.luna.game.model.EntityState
import io.luna.game.model.item.Item
import io.luna.game.model.item.shop.Shop
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.brain.BotActivity
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.Mockito.CALLS_REAL_METHODS
import org.mockito.Mockito.clearInvocations
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockStatic
import org.mockito.Mockito.never
import org.mockito.Mockito.`when`
import java.util.UUID
import java.util.concurrent.ThreadLocalRandom

/**
 * How work for a buy offer is held for one bot, what an offer has to be worth to start it, and what the bots that find
 * nothing cost.
 *
 * @author cbartram
 */
internal class ExchangeOrderHoldTest : ExchangeOrderFixture() {

    private companion object {
        const val BRONZE_AXE = 1351
        const val LOBSTER = 379
        const val SHAFT = 52
    }

    private var tick = 0L
    private var clock = System.currentTimeMillis()
    private val later get() = System.currentTimeMillis() + 60_000L

    private fun desk(world: Bot) = NativeOutputDemand.deskPromised(world.world, LOGS, System.currentTimeMillis())

    private fun hand(world: Bot) = NativeOutputDemand.promised(world.world, LOGS, System.currentTimeMillis())

    /** A new tick and a minute later, so that neither the limit of a tick nor the pause of a bot is in the way. */
    private fun next(): Long {
        nextTick(tick = ++tick)
        clock += 60_000L
        return clock
    }

    /** A bot that is short of coins, does not trade for profit, and can cut logs. */
    private fun needy(name: String = "needy"): Bot {
        val bot = bot(name, false, Item(BRONZE_AXE))
        `when`(bot.state).thenReturn(EntityState.ACTIVE)
        `when`(bot.preferences.canChooseActivity(BotActivity.PROFIT_SKILLS)).thenReturn(true)
        `when`(bot.preferences.activities).thenReturn(mapOf(BotActivity.PROFIT_SKILLS to 1.0))
        `when`(bot.skill(Skill.WOODCUTTING).staticLevel).thenReturn(1)
        `when`(bot.skill(Skill.WOODCUTTING).level).thenReturn(1)
        `when`(bot.woodcutting.level).thenReturn(1)
        BotExchangeOrders.noteCoins(bot, true)
        return bot
    }

    @Test
    fun surplusThatIsTakenToTheDesksIsHeldFromTheStart() = exchange {
        val alice = bot()
        InventoryProductionFixtures.inventory(alice, Item(LOGS, 10))
        buyOffer(10, 90)

        val identity = UUID.randomUUID().toString()
        try {
            assertNotNull(NativeProductionSaleScript.createForOutput(alice, identity, LOGS, 10, 50L, later))

            assertEquals(10L, desk(alice))
            assertEquals(0L, hand(alice), "Nothing is taken from those who buy by hand.")
        } finally {
            NativeOutputDemand.release(identity)
        }
    }

    @Test
    fun aShopDealThatIsNotFundedIsHeldFromTheStart() = exchange {
        val alice = bot()
        buyOffer(10, 90)
        val deal = NativeShopOpportunities.Deal(mock(Shop::class.java), LOGS, LOGS, 10, 500, 50L, 1.0, later,
            false, identity("deal"))

        assertTrue(NativeShopOpportunities.reserve(alice, deal))

        assertEquals(10L, desk(alice))
        assertEquals(0L, hand(alice))
        assertEquals(NativeOutputDemand.Order(LOGS, 10, 90), BotExchangeOrders.work(alice, LOGS))
    }

    @Test
    fun gatheringThatGoesOnAfterARestartHoldsItsShareAgain() = exchange {
        val alice = bot()
        buyOffer(500, 90)
        val first = identity("first")
        assertTrue(NativeOutputDemand.reserve(alice, first, mapOf(LOGS to 56L), later))
        NativeOutputDemand.release(first)

        assertTrue(NativeOutputDemand.track(alice, identity("resumed"), mapOf(LOGS to 56L), later))

        assertEquals(56L, desk(alice))
    }

    @Test
    fun anOfferThatIsWorthTooLittleStartsNoWork() = exchange {
        val alice = bot()
        val owner = buyOffer(1, 90)

        assertNull(NativeOutputDemand.orders(alice, LOGS))
        assertFalse(NativeOutputDemand.sellable(alice, LOGS, 1))
        assertFalse(NativeOutputDemand.reserve(alice, identity("one"), mapOf(LOGS to 1L), later))
        assertNull(BotExchangeOrders.work(alice, LOGS))

        // The offers of several buyers count together.
        buyOffer(1, 90)
        nextTick(tick = 1)
        assertNotNull(NativeOutputDemand.orders(alice, LOGS))
        assertTrue(NativeOutputDemand.reserve(alice, identity("two"), mapOf(LOGS to 2L), later))
        assertNotNull(BotExchangeOrders.work(alice, LOGS))
        assertNotNull(owner)
    }

    @Test
    fun whatTheBotWouldSellHasToBeWorthTheWork() = exchange {
        val alice = bot()
        buyOffer(500, 90)

        assertFalse(NativeOutputDemand.sellable(alice, LOGS, 1))
        assertTrue(NativeOutputDemand.sellable(alice, LOGS, 2))
        assertFalse(NativeOutputDemand.reserve(alice, identity("one"), mapOf(LOGS to 1L), later))
        NativeOutputDemand.mark(alice, identity("mark"), LOGS, 1L, later)
        assertNull(BotExchangeOrders.work(alice, LOGS))
        NativeOutputDemand.mark(alice, identity("mark"), LOGS, 2L, later)
        assertNotNull(BotExchangeOrders.work(alice, LOGS))
        assertTrue(NativeOutputDemand.sellable(alice, LOGS, 1), "Running work sells what it has.")
    }

    @Test
    fun aSingleItemThatIsWorthEnoughCounts() = exchange {
        val alice = bot()
        buyOffer(1, 300)

        assertTrue(NativeOutputDemand.reserve(alice, identity("one"), mapOf(LOGS to 1L), later))
        assertNotNull(BotExchangeOrders.work(alice, LOGS))
    }

    /** Runs [check] with a bot that can cut logs while somebody asks for them by hand, so that they are short. */
    private fun shortOfLogs(check: (Bot) -> Unit) = exchange {
        val alice = bot()
        `when`(alice.health).thenReturn(99)
        val script = handBuyer(LOGS, 40, 200)
        try {
            check(alice)
        } finally {
            BotMarketplace.VARROCK.releaseTradingSpot(script)
        }
    }

    private fun quote(bot: Bot, shortage: Boolean = true) = GatheringLiquidity.ordinaryOrShortage(bot, LOGS, 4.0,
        marketOnly = true, allowShortage = shortage)

    @Test
    fun aSmallOrderComesAfterAShortageListing() = shortOfLogs { alice ->
        buyOffer(5, 90)

        assertNotNull(checkNotNull(quote(alice)).shortage)
        assertTrue(checkNotNull(quote(alice, shortage = false)).marketOnly, "Without a shortage the order is left.")
    }

    @Test
    fun aLargeOrderComesBeforeAShortageListing() = shortOfLogs { alice ->
        buyOffer(100, 90)

        assertTrue(checkNotNull(quote(alice)).marketOnly)
    }

    @Test
    fun aLookThatFindsNothingPausesTheBot() = exchange {
        val alice = needy()
        offer(OfferType.BUY, 4151, 5, 90)
        val now = next()
        assertNull(MerchantWork.orderScript(alice, now))

        buyOffer(500, 90)
        for (step in 1..30) {
            nextTick(tick = ++tick)
            assertNull(MerchantWork.orderScript(alice, now + step), "It looked a moment ago.")
        }
    }

    @Test
    fun oneBotATickLooksForOrdersAndTakesNothingFromMerchants() = exchange {
        val first = needy("first")
        val second = needy("second")
        buyOffer(500, 90)
        val now = next()
        MerchantWork.orderScript(first, now)?.profitGathering?.release()

        mockStatic(ThreadLocalRandom::class.java, CALLS_REAL_METHODS).use { random ->
            assertNull(MerchantWork.orderScript(second, now))
            random.verify({ ThreadLocalRandom.current() }, never())
        }
        val decisions = MerchantWork::class.java.getDeclaredField("decisions").apply { isAccessible = true }
        assertEquals(0, decisions.getInt(MerchantWork))
    }

    @Test
    fun aBotThatLosesTheShareRollStillDoesItsMerchantWork() = exchange {
        val alice = needy()
        buyOffer(500, 90)

        var lost = 0
        var merchant = 0
        repeat(100) {
            clearInvocations(alice, alice.memory, alice.memory.supplies, alice.preferences, alice.world, world.economy,
                server.world)
            val now = next()
            val order = MerchantWork.orderScript(alice, now)
            order?.profitGathering?.let {
                it.release()
                BotExchangeOrders.gaveUp(alice, it.itemId, BotExchangeOrders.NOT_DONE)
            }
            if (order == null) {
                lost++
                val script = MerchantWork.script(alice, now = now)
                script?.profitGathering?.release()
                if (script != null) merchant++
            }
        }

        assertTrue(lost > 10, "lost $lost")
        assertTrue(merchant > 0, "No merchant work after $lost lost rolls.")
    }

    /** Asks for work for an offer until the share roll lets it through. */
    private fun startsWork(bot: Bot): BotScript? =
        (1..40).firstNotNullOfOrNull { MerchantWork.orderScript(bot, next()) }

    @Test
    fun aBotWithMuchStockStillWorksForAnOfferWithoutCoins() = exchange {
        val alice = needy()
        InventoryProductionFixtures.bank(alice, Item(BRONZE_AXE), Item(LOBSTER, 10_000))
        buyOffer(500, 90)
        val capital = BotMerchantCapital.snapshot(alice)
        assertTrue(capital.stockHeavy && capital.cashRecovery)

        assertNotNull(startsWork(alice))
    }

    @Test
    fun aBotWorksForOneOrderAtATime() = exchange {
        val alice = needy()
        buyOffer(500, 90)
        NativeOutputDemand.mark(alice, identity("running"), LOGS, 5L, later)

        assertNull(startsWork(alice))
    }

    @Test
    fun aBotWithoutASlotStartsNoWorkAndKeepsOneForTheSale() = exchange {
        val alice = bot()
        InventoryProductionFixtures.bank(alice, Item(LOBSTER, 10))
        repeat(8) { offer(OfferType.SELL, LOGS, 1, 500, alice) }
        buyOffer(500, 90)
        assertNull(NativeOutputDemand.orders(alice, LOGS))

        // An offer that is over gives its slot up on the visit.
        buyOffer(1, 500)
        nextTick(tick = ++tick)
        assertNotNull(NativeOutputDemand.orders(alice, LOGS))
        NativeOutputDemand.mark(alice, identity("running"), LOGS, 5L, later)
        assertEquals(0, BotExchangeSelling.lots(alice).size, "The one slot is for the order.")
    }

    /** A bot with one free offer slot and lobsters to spare, and with work for an offer of logs if [working]. */
    private fun oneSlotLeft(name: String, working: Boolean): Bot {
        val bot = bot(name, false, Item(LOBSTER, 500))
        `when`(bot.state).thenReturn(EntityState.ACTIVE)
        BotExchangeOrders.noteCoins(bot, true)
        repeat(7) { offer(OfferType.SELL, LOGS, 1, 500, bot) }
        if (working) {
            NativeOutputDemand.mark(bot, identity(name), LOGS, 5L, later)
            assertNotNull(BotExchangeOrders.work(bot, LOGS))
        }
        return bot
    }

    @Test
    fun ordinarySalesLeaveTheSlotOfAnOrder() = exchange {
        buyOffer(500, 90)
        // The offers of logs that stand move on the same visit, in the slots that they have.
        fun sales(bot: Bot) = BotExchangeSelling.plan(bot, next(), { 1.0 }, { 0.0 }, { 0.0 }).sales.map { it.itemId }
            .filter { it != LOGS }

        assertEquals(listOf(LOBSTER), sales(oneSlotLeft("free", working = false)))
        nextTick(tick = ++tick)
        assertEquals(emptyList<Int>(), sales(oneSlotLeft("busy", working = true)))
    }

    @Test
    fun aVisitThatWasPlannedBeforeLeavesTheSlotOfAnOrder() = exchange {
        buyOffer(500, 90)
        val alice = oneSlotLeft("alice", working = true)
        val bid = BotExchangeBuying.Bid(385, 1, 100, BotExchangeBuying.Want.FOOD, "food", 1, 0, 100L, null, null)
        val visit = ExchangeVisitBotScript(alice, listOf(BotExchangeSelling.Lot(LOBSTER, 10, 100, GUIDE, 500)),
            buys = listOf(bid))

        ExchangeVisitBotScript::class.java.getDeclaredMethod("cutToSpare").apply { isAccessible = true }.invoke(visit)

        fun left(name: String) = (ExchangeVisitBotScript::class.java.getDeclaredField(name)
            .apply { isAccessible = true }.get(visit) as List<*>).size
        assertEquals(0, left("pending"), "The sale would take the slot.")
        assertEquals(0, left("bids"), "The buy offer would take the slot.")
    }

    @Test
    fun aDealThatIsWorthTooLittleOrTakenIsNotPaidByOffers() = exchange {
        val alice = bot()
        buyOffer(500, 90)
        fun deal(quantity: Int) = NativeShopOpportunities.Deal(mock(Shop::class.java), LOGS, LOGS, quantity, 100,
            50L, 1.0, later, false)

        assertFalse(NativeShopOpportunities.paidByOffers(alice, deal(1)), "It would have no record and no buyer.")
        assertTrue(NativeShopOpportunities.paidByOffers(alice, deal(2)))

        assertTrue(NativeOutputDemand.reserve(bot("carol"), identity("all"), mapOf(LOGS to 500L), later))
        assertFalse(NativeShopOpportunities.paidByOffers(alice, deal(2)), "Another bot has taken it all on.")
    }

    @Test
    fun aBotThatLogsOutSoonDoesNotLookForOrders() = exchange {
        val alice = needy()
        buyOffer(500, 90)
        val logout = alice.world.botManager.scheduleService
        `when`(logout.getLogoutRequest(anyLong()))
            .thenReturn(Instant.ofEpochMilli(System.currentTimeMillis() + 3_600_000L + 25 * 60_000L))
        clock += 3_600_000L

        assertNull(startsWork(alice))

        `when`(logout.getLogoutRequest(anyLong())).thenReturn(null)
        assertNotNull(startsWork(alice))
    }

    @Test
    fun aBotWithABankPinTakesNoPart() = exchange {
        val alice = bot()
        buyOffer(500, 90)
        assertNotNull(NativeOutputDemand.orders(alice, LOGS))
        alice.bankPin = "1234"

        assertFalse(NativeOutputDemand.takesPart(alice))
        assertNull(NativeOutputDemand.orders(alice, LOGS))
        assertEquals(emptyMap<Int, Any>(), NativeOutputDemand.exchangeBids(alice))
        NativeOutputDemand.mark(alice, identity("pin"), LOGS, 5L, later)
        assertNull(BotExchangeOrders.work(alice, LOGS))
        assertNull(startsWork(alice))
    }

    @Test
    fun aMerchantWithMuchStockDrawsForHandWorkAsBefore() = exchange {
        val alice = bot("alice", true, Item(LOBSTER, 10_000))
        `when`(alice.skill(Skill.FLETCHING).staticLevel).thenReturn(1)
        `when`(alice.skill(Skill.FLETCHING).level).thenReturn(1)
        server.service.isEnabled = false
        val script = handBuyer(SHAFT, 50, 200)
        try {
            assertTrue(NativeProductionOpportunities.merchantHint(alice) > 0.0)
            assertTrue(BotMerchantCapital.snapshot(alice).stockHeavy)
            mockStatic(RandomUtils::class.java, CALLS_REAL_METHODS).use { random ->
                assertNull(NativeProductionOpportunities.merchantScript(alice, 30.minutes))
                random.verify { RandomUtils.weightedRoll(anyMap<Any, Double>()) }
            }
        } finally {
            BotMarketplace.VARROCK.releaseTradingSpot(script)
        }
    }

    @Test
    fun theHandPartOfASurplusSaleAsksTheHandPrice() = exchange {
        val alice = bot()
        InventoryProductionFixtures.inventory(alice, Item(LOGS, 500))
        buyOffer(20, 200)
        val script = handBuyer(LOGS, 100, 200)
        try {
            val sellSurplus = GoldAcquisitionCoordinator::class.java.getDeclaredMethod("sellSurplus", Bot::class.java,
                Set::class.java, Long::class.javaPrimitiveType).apply { isAccessible = true }
            val sale = sellSurplus.invoke(GoldAcquisitionCoordinator, alice, emptySet<Int>(), later) as Pair<*, *>

            assertEquals(100L, (sale.second as NativeProductionSaleScript).snapshot().guard.minimumPrice)
        } finally {
            BotMarketplace.VARROCK.releaseTradingSpot(script)
        }
    }
}
