package api.bot.action.trading

import api.bot.script.AlchemyKeep
import api.bot.script.InventoryProductionFixtures
import api.predef.world
import engine.bot.coordinator.MerchantingCoordinator
import engine.exchange.ExchangeOffersInterface
import engine.exchange.ExchangeWorld
import engine.exchange.Items
import engine.exchange.Items.COINS
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Item
import io.luna.game.model.item.economy.WorldEconomy
import io.luna.game.model.item.shop.BuyPolicy
import io.luna.game.model.item.shop.Currency
import io.luna.game.model.item.shop.RestockPolicy
import io.luna.game.model.item.shop.Shop
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.overlay.AbstractOverlaySet
import io.luna.util.parser.impl.ImportedWidgets
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertEquals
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
import java.time.Instant

/**
 * The rune and adamant armour that merchants keep on sale, and what a bot offers of the armour that it has outgrown.
 *
 * @author cbartram
 */
internal class BotArmourStockTest {

    companion object {
        private const val RUNE_BODY = 1127
        private const val ADAMANT_BODY = 1123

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
        values.forEach { (id, value) -> setValue(id, value) }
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

    private fun setValue(id: Int, value: Int) {
        val field = ItemDefinition::class.java.getDeclaredField("value").apply { isAccessible = true }
        values.putIfAbsent(id, field.getInt(ItemDefinition.ALL.retrieve(id)))
        field.setInt(ItemDefinition.ALL.retrieve(id), value)
    }

    private fun stock(id: Int, value: Int): Shop {
        setValue(id, value)
        val shop = Shop(server.world, "Shop $id", RestockPolicy.DEFAULT, BuyPolicy.ALL, Currency.COINS)
        check(shop.items.add(Item(id, 10)))
        val seller = mock(Npc::class.java)
        `when`(seller.id).thenReturn(522)
        shop.registerNpcSeller(Shop.NpcSeller(seller.id, 2, null, null))
        shops += shop
        `when`(server.world.shops.values()).thenReturn(shops)
        `when`(server.world.shops.catalogueSources(id)).thenReturn(mutableSetOf(shop))
        return shop
    }

    private fun bot(coins: Int = 200_000, name: String = "alice", merchant: Boolean = true,
                    bank: List<Item> = emptyList()): Bot {
        val bot = server.create(name, emptyList())
        `when`(bot.isBot).thenReturn(true)
        `when`(bot.usernameHash).thenReturn(name.hashCode().toLong())
        `when`(bot.preferences.isMerchant).thenReturn(merchant)
        `when`(economy.getPrice(anyInt())).thenReturn(40L)
        `when`(economy.peekPrice(anyInt())).thenReturn(40L)
        `when`(economy.peekPrice(RUNE_BODY)).thenReturn(65_000L)
        `when`(world.economy).thenReturn(economy)
        `when`(server.world.economy).thenReturn(economy)
        `when`(bot.world.botManager.scheduleService.getLogoutRequest(anyLong())).thenReturn(null)
        for (id in listOf(Skill.ATTACK, Skill.STRENGTH, Skill.DEFENCE, Skill.HITPOINTS)) {
            `when`(bot.skill(id).level).thenReturn(60)
            `when`(bot.skill(id).staticLevel).thenReturn(60)
        }
        if (coins > 0) InventoryProductionFixtures.bank(bot, Item(COINS, coins))
        for (item in bank) InventoryProductionFixtures.bank(bot, item)
        for (shop in shops) `when`(bot.actionHandler.shop.routed(shop)).thenReturn(true)
        return bot
    }

    private fun askedFor(shop: Shop): Int = minOf(
        BotExchangePricing.below(shop.computeBuyValue(RUNE_BODY, 1).asInt.toLong()),
        BotExchangePricing.highest(65_000L)).toInt()

    @Test
    fun aMerchantStocksABodyThatNobodyAskedFor() = withScreens {
        val shop = stock(RUNE_BODY, 80_000)
        val pick = BotArmourStock.pick(bot())!!
        assertEquals(RUNE_BODY, pick.itemId)
        assertEquals(shop, pick.shop)
        assertEquals(askedFor(shop), pick.price)
    }

    @Test
    fun aBotThatIsNoMerchantStocksNothing() = withScreens {
        stock(RUNE_BODY, 80_000)
        assertNull(BotArmourStock.pick(bot(merchant = false)))
    }

    @Test
    fun onlyAFewOfAPieceAreFetchedAtOnce() = withScreens {
        stock(RUNE_BODY, 80_000)
        val picks = (0..BotArmourStock.ON_SALE).map { BotArmourStock.pick(bot(name = "merchant$it")) }
        assertEquals(BotArmourStock.ON_SALE, picks.count { it != null })
        assertNull(picks.last())
    }

    @Test
    fun theCoinsOfTheMerchantAreALimit() = withScreens {
        stock(RUNE_BODY, 80_000)
        assertNull(BotArmourStock.pick(bot(coins = 90_000)))
    }

    @Test
    fun nothingIsStockedAtTooGreatALoss() = withScreens {
        stock(RUNE_BODY, 120_000)
        assertNull(BotArmourStock.pick(bot(coins = 500_000)))
    }

    @Test
    fun aPieceFromAnEarlierTripIsOfferedWithoutAShop() = withScreens {
        val shop = stock(RUNE_BODY, 80_000)
        // One to keep, so the other one is spare.
        val bot = bot(bank = listOf(Item(RUNE_BODY, 1), Item(RUNE_BODY, 1)))
        BotArmourStock.bought(bot, RUNE_BODY, 1, 80_000L)
        val pick = BotArmourStock.pick(bot)!!
        assertNull(pick.shop)
        assertEquals(RUNE_BODY, pick.itemId)
        assertEquals(1, pick.quantity)
        assertEquals(askedFor(shop), pick.price)
    }

    @Test
    fun aPieceThatNobodyBoughtIsNotOfferedAgainAtOnce() = withScreens {
        stock(RUNE_BODY, 80_000)
        // One to keep, so the other one is spare.
        val bot = bot(bank = listOf(Item(RUNE_BODY, 1), Item(RUNE_BODY, 1)))
        BotArmourStock.bought(bot, RUNE_BODY, 1, 80_000L)
        BotExchangeBuying.keepOff(bot, RUNE_BODY)
        assertNull(BotArmourStock.pick(bot))
    }

    @Test
    fun aWornPieceIsNotOffered() = withScreens {
        stock(RUNE_BODY, 80_000)
        val bot = bot()
        bot.equipment.set(Equipment.CHEST, Item(RUNE_BODY))
        BotExchangeMerchant.stocked(bot, RUNE_BODY, 1, 80_000L)
        val pick = BotArmourStock.pick(bot)
        assertTrue(pick == null || pick.shop != null, "the worn piece is not taken off to be offered")
    }

    private fun saveFor(bot: Bot, itemId: Int, price: Long) {
        val setter = BotSavingGoal::class.java.getDeclaredMethod("setSaved", Bot::class.java, String::class.java)
        setter.isAccessible = true
        setter.invoke(BotSavingGoal, bot, "$itemId,$price,1")
    }

    @Test
    fun theCoinsOfASavingGoalAreNotSpentOnStock() = withScreens {
        stock(RUNE_BODY, 80_000)
        val bot = bot()
        saveFor(bot, ADAMANT_BODY, 1_000_000)
        assertNull(BotArmourStock.pick(bot))
    }

    @Test
    fun thePieceThatIsTheGoalIsNotStocked() = withScreens {
        stock(RUNE_BODY, 80_000)
        val bot = bot(coins = 1_000_000)
        saveFor(bot, RUNE_BODY, 84_000)
        assertNull(BotArmourStock.pick(bot))
    }

    @Test
    fun piecesThatWaitForABuyerCountAsOnSale() = withScreens {
        stock(RUNE_BODY, 80_000)
        repeat(BotArmourStock.ON_SALE) {
            val holder = bot(name = "holder$it", bank = listOf(Item(RUNE_BODY, 1), Item(RUNE_BODY, 1)))
            BotArmourStock.bought(holder, RUNE_BODY, 1, 80_000L)
        }
        assertNull(BotArmourStock.pick(bot()))
    }

    @Test
    fun theStockOfAMerchantIsKeptFromAlchemy() = withScreens {
        val bot = bot(bank = listOf(Item(RUNE_BODY, 1)))
        BotArmourStock.bought(bot, RUNE_BODY, 1, 80_000L)
        assertEquals(1, BotArmourStock.kept(bot)[RUNE_BODY])
        assertTrue(AlchemyKeep.retained(bot, emptyMap()).getValue(RUNE_BODY) >= 1)
    }

    @Test
    fun aPieceIsNotAskedForLessThanAlchemyBrings() = withScreens {
        stock(RUNE_BODY, 80_000)
        // One to keep, so the other one is spare.
        val bot = bot(bank = listOf(Item(RUNE_BODY, 1), Item(RUNE_BODY, 1)))
        BotExchangeMerchant.stocked(bot, RUNE_BODY, 1, 40_000L)
        `when`(economy.peekPrice(RUNE_BODY)).thenReturn(20_000L)
        val pick = BotArmourStock.pick(bot)
        assertTrue(pick == null || pick.price >= BotExchangePricing.alchemyValue(bot, RUNE_BODY) * 95 / 100)
    }

    @Test
    fun theLeastThatIsTakenForStockLeavesRoomForTheLoss() = withScreens {
        stock(RUNE_BODY, 80_000)
        // One to keep, so the other one is spare.
        val bot = bot(bank = listOf(Item(RUNE_BODY, 1), Item(RUNE_BODY, 1)))
        BotArmourStock.bought(bot, RUNE_BODY, 1, 80_000L)
        assertEquals(72_000L, BotExchangeMerchant.unitCost(bot, RUNE_BODY))
        assertTrue(BotExchangePricing.saleFloor(bot, RUNE_BODY) <= BotArmourStock.pick(bot)!!.price)
    }

    @Test
    fun aMerchantLooksAgainSoonWhenTheWayToTheShopIsNotKnownYet() = withScreens {
        val shop = stock(RUNE_BODY, 80_000)
        val bot = bot()
        `when`(bot.actionHandler.shop.routed(shop)).thenReturn(false, true)
        `when`(bot.actionHandler.shop.routing()).thenReturn(true)
        val now = System.currentTimeMillis()
        assertNull(BotArmourStock.pick(bot, now))
        assertEquals(RUNE_BODY, BotArmourStock.pick(bot, now + 2 * 60_000L)!!.itemId)
    }

    @Test
    fun aMerchantGoesForArmourBetweenActivities() = withScreens {
        stock(RUNE_BODY, 80_000)
        val merchant = bot()
        val overlays = AbstractOverlaySet(merchant)
        `when`(merchant.overlays).thenReturn(overlays)
        assertNotNull(MerchantingCoordinator.armourErrand(merchant))
        assertNull(MerchantingCoordinator.armourErrand(bot(name = "bob", merchant = false)))
    }

    @Test
    fun aPieceThatWasNotBoughtInAShopIsNotOfferedAsStock() = withScreens {
        stock(RUNE_BODY, 80_000)
        val bot = bot(bank = listOf(Item(RUNE_BODY, 1)))
        BotExchangeMerchant.stocked(bot, RUNE_BODY, 1, 80_000L)
        assertNull(BotArmourStock.pick(bot))
    }

    @Test
    fun aPieceThatTheMerchantKeepsToWearIsNotOffered() = withScreens {
        stock(ADAMANT_BODY, 16_000)
        `when`(economy.peekPrice(ADAMANT_BODY)).thenReturn(16_000L)
        val bot = bot(bank = listOf(Item(ADAMANT_BODY, 1)))
        BotArmourStock.bought(bot, ADAMANT_BODY, 1, 16_000L)
        val pick = BotArmourStock.pick(bot)
        assertTrue(pick == null || pick.shop != null)
    }

    @Test
    fun aPieceThatIsGoneIsNoLongerNotedAsFromAShop() = withScreens {
        val bot = bot()
        BotArmourStock.bought(bot, RUNE_BODY, 1, 80_000L)
        BotExchangeMerchant.sold(bot, RUNE_BODY, 1, 76_000L, "on the exchange")
        BotExchangeMerchant.stocked(bot, RUNE_BODY, 1, 70_000L)
        assertTrue(BotArmourStock.kept(bot).isEmpty())
        assertEquals(70_000L, BotExchangeMerchant.unitCost(bot, RUNE_BODY))
    }

    @Test
    fun noTripForArmourBeginsShortlyBeforeALogout() = withScreens {
        stock(RUNE_BODY, 80_000)
        val merchant = bot()
        val overlays = AbstractOverlaySet(merchant)
        `when`(merchant.overlays).thenReturn(overlays)
        `when`(merchant.world.botManager.scheduleService.getLogoutRequest(anyLong())).thenReturn(Instant.now())
        assertNull(MerchantingCoordinator.armourErrand(merchant))
    }

    @Test
    fun anUnsoldUpgradeIsKeptAndBlocksNobody() = withScreens {
        stock(RUNE_BODY, 80_000)
        val holders = (0 until BotArmourStock.ON_SALE).map {
            bot(name = "keeper$it", bank = listOf(Item(RUNE_BODY, 1)))
                .also { holder -> BotArmourStock.bought(holder, RUNE_BODY, 1, 80_000L) }
        }
        assertEquals(RUNE_BODY, BotArmourStock.pick(bot(name = "buyer"))?.itemId)
        val holder = holders.first()
        assertNull(BotArmourStock.pick(holder))
        assertTrue(BotArmourStock.kept(holder).isEmpty())
        assertNull(BotExchangeMerchant.holding(holder, RUNE_BODY))
    }

    @Test
    fun stockIsNeverAskedBelowTheShopPriceLessTheLoss() = withScreens {
        stock(RUNE_BODY, 80_000)
        val bot = bot(bank = listOf(Item(RUNE_BODY, 1)))
        BotArmourStock.bought(bot, RUNE_BODY, 1, 80_000L)
        `when`(economy.peekPrice(RUNE_BODY)).thenReturn(50_000L)
        val floor = BotExchangePricing.saleFloor(bot, RUNE_BODY)
        val tax = bot.world.exchange!!.saleTax(RUNE_BODY, floor.toInt(), 1) ?: 0L
        assertTrue(floor - tax >= 72_000L, "floor $floor, tax $tax")
        val asked = BotExchangeSelling.askingPrice(bot, RUNE_BODY)
        assertTrue(asked == 0 || asked >= floor, "asked $asked")
    }

    @Test
    fun anOutgrownBodyIsSpareAndTheBetterOneIsNot() = withScreens {
        val bot = bot(merchant = false, bank = listOf(Item(RUNE_BODY, 1), Item(ADAMANT_BODY, 1)))
        assertEquals(1, BotTradeManager.saleableAmount(bot, ADAMANT_BODY))
        assertEquals(0, BotTradeManager.saleableAmount(bot, RUNE_BODY))
    }
}
