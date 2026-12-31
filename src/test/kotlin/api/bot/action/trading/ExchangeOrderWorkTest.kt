package api.bot.action.trading

import engine.bot.coordinator.skill.ProductionCatalogue
import io.luna.game.model.def.ItemExchangeDefinition
import api.predef.*
import engine.bot.coordinator.GeneralProfitCoordinator
import engine.bot.coordinator.MerchantWork
import engine.bot.coordinator.skill.NativeProductionOpportunities
import engine.exchange.Items.LOGS
import engine.exchange.OfferType
import io.luna.game.model.item.Item
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.brain.BotActivity
import io.luna.game.model.mob.Skill
import io.luna.game.model.EntityState
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.Mockito.CALLS_REAL_METHODS
import org.mockito.Mockito.clearInvocations
import org.mockito.Mockito.mockStatic
import org.mockito.Mockito.never
import org.mockito.Mockito.`when`
import java.util.concurrent.ThreadLocalRandom
import kotlin.time.Duration.Companion.minutes

/**
 * The work for a buy offer that a bot that needs coins takes up.
 *
 * @author cbartram
 */
internal class ExchangeOrderWorkTest : ExchangeOrderFixture() {

    private companion object {
        const val BRONZE_AXE = 1351
        const val SHAFT = 52
    }

    private var tick = 0L
    private var clock = System.currentTimeMillis()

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

    /** A new tick and a minute later, so that neither the limit of a tick nor the pause of the bot is in the way. */
    private fun later(): Long {
        nextTick(tick = ++tick)
        clock += 60_000L
        return clock
    }

    private fun logOrder() = buyOffer(500, 90)

    private fun drawsNothing(check: () -> Unit) {
        mockStatic(ThreadLocalRandom::class.java, CALLS_REAL_METHODS).use { random ->
            check()
            random.verify({ ThreadLocalRandom.current() }, never())
        }
    }

    @Test
    fun aShortBotGetsWorkForAnOfferInMostOfItsOutings() = exchange {
        val bot = needy()
        logOrder()

        val rolls = 200
        val started = (1..rolls).count {
            // The mocks would keep every call of all rolls otherwise.
            clearInvocations(bot, bot.memory, bot.memory.supplies, bot.preferences, bot.world, world.economy,
                server.world)
            val script = MerchantWork.orderScript(bot, later())
            // A bot holds on to what it took on, so it is given back for the next roll.
            script?.profitGathering?.let {
                it.release()
                // A bot takes on one order at a time.
                BotExchangeOrders.gaveUp(bot, it.itemId, BotExchangeOrders.NOT_DONE)
            }
            script != null
        }

        println("Share of the outings of a needy bot that go to a buy offer: ${started.toDouble() / rolls}")
        assertTrue(started.toDouble() / rolls in 0.7..0.9, "share ${started.toDouble() / rolls}")
    }

    @Test
    fun aShortBotGetsNoneWithoutAnOfferOrWithAClosedExchange() = exchange {
        val bot = needy()
        drawsNothing { assertNull(MerchantWork.orderScript(bot, later())) }

        buyOffer(500, 10)
        drawsNothing { assertNull(MerchantWork.orderScript(bot, later())) }

        logOrder()
        server.service.isEnabled = false
        drawsNothing { assertNull(MerchantWork.orderScript(bot, later())) }
        drawsNothing { assertNull(MerchantWork.script(bot, now = later())) }
    }

    @Test
    fun anOfferThatItCanNotWorkForDrawsNothing() = exchange {
        val bot = needy()
        offer(OfferType.BUY, 4151, 5, 90)

        drawsNothing { assertNull(MerchantWork.orderScript(bot, later())) }
    }

    @Test
    fun theOrdinaryMerchantVisitTakesAShortBotToo() = exchange {
        val bot = needy()
        logOrder()

        assertTrue((1..200).any { MerchantWork.script(bot, now = later()) != null })
    }

    @Test
    fun theOutingOfAShortBotAsksForSuchWorkFirst() = exchange {
        logOrder()

        // Each bot asks once, as the outing does, and pauses afterwards.
        assertTrue((1..30).any {
            val bot = needy("needy$it")
            later()
            GeneralProfitCoordinator.regularJobs(bot, 30.minutes, null, false, false).first()() != null
        })
    }

    @Suppress("UNCHECKED_CAST")
    private fun hints(bot: Bot): List<Any> = NativeProductionOpportunities::class.java
        .getDeclaredMethod("orderHints", Bot::class.java).apply { isAccessible = true }
        .invoke(NativeProductionOpportunities, bot) as List<Any>

    @Test
    fun whatCanBeMadeForOffersLeavesOutOwnOnesAndStartsElsewhereForEveryBot() = exchange {
        val alice = bot()
        assertEquals(emptyList<Any>(), hints(alice))
        offer(OfferType.BUY, SHAFT, 300, 60, alice)
        nextTick(tick = 1)
        assertEquals(emptyList<Any>(), hints(alice))

        offer(OfferType.BUY, SHAFT, 300, 60)
        offer(OfferType.BUY, 1777, 30, 90)
        nextTick(tick = 2)
        val lists = (1..12).map { hints(bot("bot$it")) }
        assertTrue(lists.first().size > 1)
        assertEquals(1, lists.map { it.toSet() }.distinct().size)
        assertTrue(lists.map { it.first() }.distinct().size > 1)

        server.service.isEnabled = false
        assertEquals(emptyList<Any>(), hints(alice))
    }

    @Test
    fun aHuntCountsAnOfferForNoMoreThanTheGuidePrice() = exchange {
        val alice = bot()
        assertEquals(300L, NativeOutputDemand.huntPrice(alice, LOGS, 300L), "Nothing is on offer.")
        buyOffer(10, 300)

        assertTrue(NativeOutputDemand.paysAtGuide(alice, LOGS, 500L, 10L))
        assertFalse(NativeOutputDemand.paysAtGuide(alice, LOGS, 2_000L, 10L))
        assertTrue(NativeOutputDemand.paysAtGuide(alice, LOGS, 0L, 10L), "No coins are spent.")
        assertEquals(100L, NativeOutputDemand.huntPrice(alice, LOGS, 300L))
        assertEquals(60L, NativeOutputDemand.huntPrice(alice, LOGS, 60L))

        server.service.isEnabled = false
        assertEquals(300L, NativeOutputDemand.huntPrice(alice, LOGS, 300L))
    }

    @Test
    fun gatheringSuppliesAreNotBoughtForMoreThanTheGuidePrice() = exchange {
        val alice = bot()
        buyOffer(500, 300)
        fun quote(cost: Double) = ProfitGatheringDemand.quote(alice, LOGS, unitCost = cost, marketOnly = true)

        assertNotNull(quote(50.0))
        assertNull(quote(150.0))
    }

    /** Prints what a decision costs with the wanted items of the live server, on mocked bots. */
    @Test
    fun theCostOfLookingAtManyWantedItems() = exchange {
        val bot = needy()
        val items = ProductionCatalogue.byOutput.keys.filter { ItemExchangeDefinition.canTrade(it) }.take(110)
        items.chunked(8).forEach { chunk ->
            val buyer = bot("buyer${chunk.first()}", merchant = false)
            chunk.forEach { offer(OfferType.BUY, it, 2, 90, buyer) }
        }
        later()
        repeat(20) { NativeProductionOpportunities.merchantHint(bot, ordersOnly = true) }
        clearInvocations(bot, bot.memory, bot.memory.supplies, bot.preferences, bot.world)

        val start = System.nanoTime()
        // Each in a tick of its own, as each decision is.
        repeat(10) {
            nextTick(tick = ++tick)
            NativeProductionOpportunities.merchantHint(bot, ordersOnly = true)
        }

        println("A look at ${items.size} wanted items takes ${(System.nanoTime() - start) / 10_000_000.0} ms.")
    }
}
