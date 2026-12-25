package api.bot.action.trading

import api.bot.script.InventoryProductionFixtures
import api.predef.farming
import api.predef.world
import engine.bot.coordinator.MerchantingCoordinator
import io.luna.game.model.def.NotedItem
import io.luna.game.model.item.Item
import io.luna.game.model.item.economy.WorldEconomy
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.*

/**
 * Verifies that a handful of Herblore stock reaches the market while other supplies keep their ordinary lots.
 *
 * @author cbartram
 */
class BotSmallLotSaleTest {

    companion object {
        private const val GRIMY_RANARR = 207
        private const val SNAPE_GRASS = 231
        private const val RANARR_SEED = 5295
        private const val LOGS = 1511
        private val notes = ArrayList<NotedItem>()

        @JvmStatic
        @BeforeAll
        fun fixtures() {
            InventoryProductionFixtures.initializeCombat()
            for (id in listOf(GRIMY_RANARR, SNAPE_GRASS, LOGS)) notes += NotedItem(id)
        }

        @JvmStatic
        @AfterAll
        fun removeNotes() = notes.forEach(NotedItem::close)
    }

    private val bot = InventoryProductionFixtures.bot()
    private val fixtureWorld = world
    private val originalEconomy = fixtureWorld.economy
    private val strategy = mock(BotTradePrice::class.java)

    @BeforeEach
    fun floorPrices() {
        val economy = mock(WorldEconomy::class.java)
        `when`(economy.getPrice(anyInt())).thenReturn(25L)
        `when`(economy.getRealPrice(anyInt())).thenReturn(25.0)
        `when`(fixtureWorld.economy).thenReturn(economy)
        `when`(strategy.applySell(anyLong())).thenAnswer { it.getArgument<Long>(0) }
        `when`(bot.preferences.isSkiller).thenReturn(true)
    }

    @AfterEach
    fun restoreEconomy() {
        `when`(fixtureWorld.economy).thenReturn(originalEconomy)
    }

    private fun listed(purpose: BotTradePurpose = BotTradePurpose.SELL, routine: Boolean = true): Map<Int, Int> =
        BotTradeManager.computeOfferItems(bot, strategy, purpose, nativeTrade = true, routineSale = routine)
            .associate { it.item.id to it.item.amount }

    @Test
    fun fiveHerbsOrSecondariesAreListedAndFiveLogsAreNot() {
        InventoryProductionFixtures.bank(bot, Item(GRIMY_RANARR, 5), Item(SNAPE_GRASS, 5), Item(LOGS, 5))

        assertEquals(mapOf(GRIMY_RANARR to 5, SNAPE_GRASS to 5), listed())
        assertEquals(mapOf(GRIMY_RANARR to 5, SNAPE_GRASS to 5), listed(routine = false))
    }

    @Test
    fun merchantsListSmallLotsBelowTheirMinimumStackValue() {
        `when`(bot.preferences.isMerchant).thenReturn(true)
        InventoryProductionFixtures.bank(bot, Item(SNAPE_GRASS, 5), Item(LOGS, 5))

        assertEquals(mapOf(SNAPE_GRASS to 5), listed())
    }

    @Test
    fun fourHerbsStayInTheBank() {
        InventoryProductionFixtures.bank(bot, Item(GRIMY_RANARR, 4))

        assertTrue(listed().isEmpty())
    }

    @Test
    fun aBotTooLowForAHerbSeedOffersItsOnlyOne() {
        `when`(bot.farming.staticLevel).thenReturn(1)
        `when`(bot.farming.level).thenReturn(1)
        InventoryProductionFixtures.bank(bot, Item(RANARR_SEED, 1))
        assertEquals(mapOf(RANARR_SEED to 1), listed())
    }

    @Test
    fun logsKeepTheirOrdinaryLot() {
        // Too cheap to qualify by value, so that only the size of the lot counts.
        `when`(fixtureWorld.economy.getPrice(LOGS)).thenReturn(5L)
        `when`(fixtureWorld.economy.getRealPrice(LOGS)).thenReturn(5.0)
        InventoryProductionFixtures.bank(bot, Item(LOGS, 49))
        assertTrue(listed().isEmpty())

        InventoryProductionFixtures.bank(bot, Item(LOGS, 1))
        assertEquals(mapOf(LOGS to 50), listed())
    }

    @Test
    fun aSmallLotIsReasonEnoughForTheFollowUpSale() {
        InventoryProductionFixtures.bank(bot, Item(LOGS, 5))
        assertNull(MerchantingCoordinator.sellingPurpose(bot))

        InventoryProductionFixtures.bank(bot, Item(SNAPE_GRASS, 5))
        assertEquals(BotTradePurpose.SELL, MerchantingCoordinator.sellingPurpose(bot))
    }

    @Test
    fun aLargeStockIsStillSoldInOrdinaryLots() {
        assertEquals(50, BotSupplyLots.saleQuantity(200, 1_000, funded = 0, listed = 0, minimum = 5))
        assertEquals(10, BotSupplyLots.saleQuantity(200, 1_000, funded = 0, listed = 40, minimum = 5))
        assertEquals(0, BotSupplyLots.saleQuantity(200, 1_000, funded = 0, listed = 46, minimum = 5))
        assertEquals(0, BotSupplyLots.saleQuantity(200, 1_000, funded = 0, listed = 10))
    }

    @Test
    fun theSmallLotCoversEveryFormAndLeavesVialsAndAshesOut() {
        for (id in listOf(199, 249, 91, 99, 221, 231, 237, 235, 1973, 1975, GRIMY_RANARR + 1)) {
            assertEquals(5, BotSupplyLots.minimumLot(id), "item=$id")
        }
        for (id in listOf(5291, RANARR_SEED)) assertEquals(1, BotSupplyLots.minimumLot(id), "One seed fills a patch.")
        for (id in listOf(227, 229, 592, LOGS, 556, 139)) {
            assertEquals(50, BotSupplyLots.minimumLot(id), "item=$id")
        }
    }
}
