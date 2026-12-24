package api.bot.action.trading

import api.bot.script.InventoryProductionFixtures
import api.predef.world
import game.bot.scripts.trading.TradeBotScript
import io.luna.game.model.EntityState
import io.luna.game.model.def.NotedItem
import io.luna.game.model.item.Item
import io.luna.game.model.item.economy.WorldEconomy
import io.luna.game.model.mob.bot.Bot
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.*

/**
 * Verifies that a seller of herbs only looks for a market where somebody asks for something it can spare.
 *
 * @author cbartram
 */
class HerbloreStockMarketTest {

    companion object {
        private const val GRIMY_TARROMIN = 203
        private const val SNAPE_GRASS = 231
        private const val PRAYER_POTION = 139
        private const val COINS = 995
        private const val LOGS = 1511
        private val notes = ArrayList<NotedItem>()

        @JvmStatic
        @BeforeAll
        fun fixtures() {
            InventoryProductionFixtures.initializeCombat()
            for (id in listOf(GRIMY_TARROMIN, SNAPE_GRASS, PRAYER_POTION, LOGS)) notes += NotedItem(id)
        }

        @JvmStatic
        @AfterAll
        fun removeNotes() = notes.forEach(NotedItem::close)
    }

    private val fixtureWorld = world
    private val originalEconomy = fixtureWorld.economy
    private val traders = ArrayList<Pair<BotMarketplace, TradeBotScript>>()

    @AfterEach
    fun restoreEconomy() {
        traders.forEach { (market, trader) -> market.releaseTradingSpot(trader) }
        `when`(fixtureWorld.economy).thenReturn(originalEconomy)
    }

    private fun seller(vararg items: Item): Bot {
        val economy = mock(WorldEconomy::class.java)
        `when`(economy.getRealPrice(anyInt())).thenReturn(25.0)
        `when`(fixtureWorld.economy).thenReturn(economy)
        val bot = InventoryProductionFixtures.bot()
        `when`(bot.preferences.isSkiller).thenReturn(true)
        InventoryProductionFixtures.bank(bot, *items)
        return bot
    }

    private fun set(script: TradeBotScript, name: String, value: Any) =
        TradeBotScript::class.java.getDeclaredField(name).apply { isAccessible = true }.set(script, value)

    private fun get(script: TradeBotScript, name: String): Any? =
        TradeBotScript::class.java.getDeclaredField(name).apply { isAccessible = true }.get(script)

    /**
     * Puts a brewer on a trading spot of [market] who asks for five of an item and has the coins for them.
     */
    private fun brewer(market: BotMarketplace, id: Int): TradeBotScript {
        val bot = InventoryProductionFixtures.bot()
        `when`(bot.position).thenReturn(market.arrival)
        InventoryProductionFixtures.inventory(bot, Item(COINS, 1_000))
        val script = InventoryProductionFixtures.active(TradeBotScript(bot, BotTradePurpose.BUY, market,
            purchaseTarget = Item(id, 5), purchasePrice = 40, purchaseDeadline = System.currentTimeMillis() + 600_000L,
            asking = true))
        `when`(bot.scriptStack.current()).thenReturn(script)
        set(script, "prepared", true)
        set(script, "carriedOffer", mapOf(COINS to 1_000))
        set(script, "expected", listOf(BotTradeItem(Item(id, 5), 40, BotTradePurpose.BUY, bot)))
        assertNotNull(market.reserveTradingSpot(script))
        traders += market to script
        return script
    }

    private fun sellerAt(market: BotMarketplace, vararg items: Item): Bot =
        seller(*items).also { `when`(it.position).thenReturn(market.arrival) }

    @Test
    fun aSellerLooksForTheMarketWhereABrewerAsks() {
        brewer(BotMarketplace.FALADOR_PARK, GRIMY_TARROMIN)

        assertEquals(BotMarketplace.FALADOR_PARK,
            HerbloreStock.market(sellerAt(BotMarketplace.VARROCK, Item(GRIMY_TARROMIN, 5))))
        assertNull(HerbloreStock.market(sellerAt(BotMarketplace.VARROCK, Item(GRIMY_TARROMIN, 4))))
        assertNull(HerbloreStock.market(sellerAt(BotMarketplace.VARROCK, Item(SNAPE_GRASS, 5))), "Nobody asks for it.")
        assertNull(HerbloreStock.market(sellerAt(BotMarketplace.VARROCK, Item(LOGS, 500))))
    }

    @Test
    fun theNearestOfSeveralBrewersIsServed() {
        brewer(BotMarketplace.VARROCK, GRIMY_TARROMIN)
        brewer(BotMarketplace.CATHERBY, GRIMY_TARROMIN)

        for (home in listOf(BotMarketplace.VARROCK, BotMarketplace.CATHERBY))
            assertEquals(home, HerbloreStock.market(sellerAt(home, Item(GRIMY_TARROMIN, 5))))
    }

    @Test
    fun aDeliveryBringsWhatTheBrewerAsksFor() {
        brewer(BotMarketplace.FALADOR_PARK, SNAPE_GRASS)

        val seller = sellerAt(BotMarketplace.VARROCK, Item(GRIMY_TARROMIN, 50), Item(SNAPE_GRASS, 5))
        val trip = HerbloreStock.delivery(seller, System.currentTimeMillis())!!
        assertEquals(BotMarketplace.FALADOR_PARK, trip.profitMarketplace())
        assertEquals(SNAPE_GRASS, get(trip, "saleTarget"))
        assertEquals(BotTradePurpose.SELL, get(trip, "purpose"))
    }

    @Test
    fun oneSellerAtATimeSetsOutForABrewer() {
        brewer(BotMarketplace.VARROCK, PRAYER_POTION)
        val now = System.currentTimeMillis()
        fun seller() = sellerAt(BotMarketplace.VARROCK, Item(PRAYER_POTION, 50))

        assertNotNull(HerbloreStock.delivery(seller(), now), "Prayer potions are delivered too.")
        assertNull(HerbloreStock.delivery(seller(), now + 60_000L), "The first seller is still on the way.")
        assertNotNull(HerbloreStock.delivery(seller(), now + 4 * 60_000L), "The first seller may not have made it.")
    }

    @Test
    fun nobodySetsOutTooSoonOrWithTheWrongThing() {
        brewer(BotMarketplace.VARROCK, GRIMY_TARROMIN)
        val now = System.currentTimeMillis()
        assertNull(HerbloreStock.delivery(sellerAt(BotMarketplace.VARROCK, Item(SNAPE_GRASS, 50)), now))

        val tired = sellerAt(BotMarketplace.VARROCK, Item(GRIMY_TARROMIN, 5))
        BotMarketCooldown.defer(tired, BotTradePurpose.SELL, now)
        assertNull(HerbloreStock.delivery(tired, now))
        assertNotNull(HerbloreStock.delivery(tired, now + 6 * 60_000L))
    }

    @Test
    fun withoutABuyerThereIsNoSpecialMarket() {
        assertNull(HerbloreStock.market(seller(Item(GRIMY_TARROMIN, 5))))
        assertNull(HerbloreStock.market(seller(Item(GRIMY_TARROMIN, 4))))
        assertNull(HerbloreStock.market(seller(Item(LOGS, 500))))
    }

    @Test
    fun withoutABuyerNobodySetsOut() {
        assertNull(HerbloreStock.delivery(seller(Item(GRIMY_TARROMIN, 50)), System.currentTimeMillis()))
    }

    @Test
    fun aBuyerOfHerbloreGoodsIsOneThatIsPrepared() {
        fun buyer(id: Int, prepared: Boolean): TradeBotScript = TradeBotScript(InventoryProductionFixtures.bot(),
            BotTradePurpose.BUY).also { script ->
            fun set(name: String, value: Any) =
                TradeBotScript::class.java.getDeclaredField(name).apply { isAccessible = true }.set(script, value)
            set("prepared", prepared)
            set("expected", listOf(BotTradeItem(Item(id, 5), 40, BotTradePurpose.BUY, script.bot)))
        }
        assertTrue(buyer(GRIMY_TARROMIN, true).asksForHerblore())
        assertTrue(buyer(139, true).asksForHerblore(), "Prayer potions are delivered too.")
        assertFalse(buyer(GRIMY_TARROMIN, false).asksForHerblore())
        assertFalse(buyer(LOGS, true).asksForHerblore())
    }

    @Test
    fun onlyPreparedHerbMerchantsTakeAnyHerb() {
        fun merchant(name: String, prepared: Boolean): TradeBotScript {
            val bot = InventoryProductionFixtures.bot()
            `when`(bot.username).thenReturn(name)
            `when`(bot.state).thenReturn(EntityState.ACTIVE)
            return TradeBotScript(bot, BotTradePurpose.MERCHANT_BUY).also { script ->
                TradeBotScript::class.java.getDeclaredField("prepared").apply { isAccessible = true }.set(script, prepared)
            }
        }
        val names = (0..2_000).map { "merchant$it" }.groupBy(BotMerchantSpecialty::forAccount)
        val herbs = names.getValue(BotMerchantSpecialty.HERBS).first()

        assertTrue(merchant(herbs, true).asksForAny(listOf(GRIMY_TARROMIN)))
        assertFalse(merchant(herbs, true).asksForAny(listOf(LOGS)))
        assertFalse(merchant(herbs, false).asksForAny(listOf(GRIMY_TARROMIN)))
        assertFalse(merchant(names.getValue(BotMerchantSpecialty.GENERAL).first(), true).asksForAny(listOf(GRIMY_TARROMIN)))
    }
}
