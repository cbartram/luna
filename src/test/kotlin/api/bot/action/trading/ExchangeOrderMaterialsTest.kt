package api.bot.action.trading

import api.bot.script.InventoryProductionFixtures
import api.predef.*
import engine.bot.coordinator.skill.BotProductionPlanner
import engine.exchange.Items.LOGS
import engine.exchange.OfferType
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.bot.Bot
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.mockito.Mockito.anyInt
import org.mockito.Mockito.`when`
import kotlin.time.Duration.Companion.minutes

/**
 * Materials that are on sale at the desks, for a bot that works out what it can make for a buy offer.
 *
 * @author cbartram
 */
internal class ExchangeOrderMaterialsTest : ExchangeOrderFixture() {

    private companion object {
        const val KNIFE = 946
        const val SHAFT = 52
        const val COINS = 995
    }

    private fun fletcher(merchant: Boolean = true, name: String = "fletcher"): Bot =
        bot(name, merchant, Item(KNIFE), Item(COINS, 100_000)).also {
            `when`(it.skill(Skill.FLETCHING).staticLevel).thenReturn(1)
            `when`(it.skill(Skill.FLETCHING).level).thenReturn(1)
        }

    private fun plan(bot: Bot) = BotProductionPlanner.select(bot, Skill.FLETCHING, 1, false, 30.minutes,
        merchantOutput = SHAFT, maximumCoinsLimit = 50_000)

    private fun shaftOrder() = offer(OfferType.BUY, SHAFT, 300, 60)

    @Test
    fun materialsAtTheDesksCount() = exchange {
        val alice = fletcher()
        shaftOrder()
        offer(OfferType.SELL, LOGS, 20, 100)

        val script = plan(alice)

        assertNotNull(script)
        assertEquals(100L, script!!.productionPlan?.maximumUnitPrices?.get(LOGS))
    }

    @Test
    fun noLogsAtTheDesksMeanNoPlan() = exchange {
        shaftOrder()

        assertNull(plan(fletcher()))
    }

    @Test
    fun aBotThatTakesNoPartDoesNotCountThem() = exchange {
        // It is asked by hand, so that only the materials decide.
        val idle = fletcher(merchant = false)
        offer(OfferType.SELL, LOGS, 20, 100)
        val script = handBuyer(SHAFT, 60, 300)
        try {
            assertNull(plan(idle))
            assertNotNull(plan(fletcher(name = "carol")))
        } finally {
            BotMarketplace.VARROCK.releaseTradingSpot(script)
        }
    }

    @Test
    fun dearMaterialsDoNotCount() = exchange {
        shaftOrder()
        offer(OfferType.SELL, LOGS, 20, 150)

        assertNull(plan(fletcher()))
    }

    @Test
    fun ownMaterialsOfferedForSaleDoNotCount() = exchange {
        val alice = fletcher()
        shaftOrder()
        offer(OfferType.SELL, LOGS, 20, 100, alice)

        assertNull(plan(alice))
    }

    @Test
    fun coinsDoNotGoIntoWhatOnlyTheOrderWouldPayFor() = exchange {
        val alice = fletcher()
        offer(OfferType.BUY, SHAFT, 300, 60)
        offer(OfferType.SELL, LOGS, 20, 100)
        `when`(world.economy.peekPrice(SHAFT)).thenReturn(5L)

        assertNull(plan(alice))
    }

    @Test
    fun aSecondBotFindsTheOrderTaken() = exchange {
        val alice = fletcher()
        val carol = fletcher(name = "carol")
        offer(OfferType.BUY, SHAFT, 60, 60)
        offer(OfferType.SELL, LOGS, 20, 100)

        assertNotNull(plan(alice))
        assertNull(plan(carol))
    }
}
