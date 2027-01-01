package api.bot.script

import engine.bot.coordinator.CampChoice
import api.bot.script.AlchemyKeep
import org.mockito.Mockito.mockStatic
import org.mockito.Mockito.CALLS_REAL_METHODS
import org.mockito.MockedStatic
import io.luna.game.model.def.EquipmentDefinition
import io.luna.util.parser.impl.ImportedWidgets
import api.predef.SKILL_MAGIC
import api.predef.SKILL_MINING
import api.bot.action.trading.BotExchangeMerchant
import api.bot.action.trading.BotExchangePricing
import api.bot.action.trading.BotExchangeSelling
import api.predef.world
import engine.bot.coordinator.LootAlchemyScript
import engine.bot.economy.ItemSales
import engine.exchange.ExchangeOffer
import engine.exchange.ExchangeOffersInterface
import engine.exchange.ExchangeResult
import engine.exchange.ExchangeWorld
import engine.exchange.Items
import engine.exchange.Items.COINS
import engine.exchange.OfferType
import game.bot.scripts.skills.AlchemyBotScript
import game.skill.magic.lowHighAlch.AlchemyType
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.item.Item
import io.luna.game.model.item.economy.WorldEconomy
import io.luna.game.model.item.shop.Currency
import io.luna.game.model.item.shop.Shop
import io.luna.game.model.mob.bot.Bot
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.Mockito.clearInvocations
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import java.nio.file.Path
import kotlin.time.Duration.Companion.minutes

/**
 * What a bot gets for its spare gear and goods, and what it alchs of them.
 *
 * @author cbartram
 */
internal class AlchemyWorthTest {

    companion object {
        private const val PLATEBODY = 1127
        private const val ADAMANT_PLATEBODY = 1123
        private const val DHIDE_BODY = 2503
        private const val RUNE_AXE = 1359
        private const val MIRROR_SHIELD = 4156
        private const val RUNE_PICKAXE = 1275
        private const val PARTYHAT = 1038
        private const val NATURE = 561
        private const val FIRE = 554
        private const val GUIDE = 60_000L
        private const val NATURE_GUIDE = 200L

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
    private val payout get() = AlchemyType.HIGH.coinPayout(api.predef.itemDef(PLATEBODY)).toLong()
    private val values = HashMap<Int, Int>()

    /** The definitions of the fixtures have no values, which alchemy goes by. */
    private fun worth(id: Int, value: Int) {
        val field = ItemDefinition::class.java.getDeclaredField("value").apply { isAccessible = true }
        values.putIfAbsent(id, field.getInt(ItemDefinition.ALL.retrieve(id)))
        field.setInt(ItemDefinition.ALL.retrieve(id), value)
    }

    private lateinit var widgets: MockedStatic<ImportedWidgets>

    @BeforeEach
    fun start() {
        // The cache of these tests holds no screens of the exchange.
        widgets = mockStatic(ImportedWidgets::class.java, CALLS_REAL_METHODS)
        exchangeScreens(true)
        server = ExchangeWorld(folder)
        `when`(economy.peekPrice(anyInt())).thenAnswer { price(it.getArgument(0)) }
        `when`(economy.getPrice(anyInt())).thenAnswer { price(it.getArgument(0)) }
        `when`(economy.getRealPrice(anyInt())).thenAnswer { price(it.getArgument<Int>(0)).toDouble() }
        `when`(world.economy).thenReturn(economy)
        `when`(server.world.economy).thenReturn(economy)
        ItemSales.clear()
        worth(PLATEBODY, 65_000)
        worth(PARTYHAT, 1)
    }

    private fun exchangeScreens(there: Boolean) {
        widgets.`when`<Boolean> { ImportedWidgets.isInCache(ExchangeOffersInterface.SCREEN) }.thenReturn(there)
        widgets.`when`<Boolean> { ImportedWidgets.isInCache(ExchangeOffersInterface.ITEMS) }.thenReturn(there)
    }

    @AfterEach
    fun restore() {
        widgets.close()
        values.toMap().forEach { (id, value) -> worth(id, value) }
        ItemSales.clear()
        `when`(world.economy).thenReturn(originalEconomy)
    }

    private fun price(id: Int): Long = when (id) {
        NATURE -> NATURE_GUIDE
        FIRE -> 5L
        else -> GUIDE
    }

    @Test
    fun aCampCountsGearThatNobodyBuysAtWhatItBringsAndNotAtItsGuidePrice() {
        val alcher = bot()
        // Nobody bought one, so High Alchemy is what it brings, and not the guide price of 60,000.
        assertEquals((65_000 * 0.6).toLong() - NATURE_GUIDE, CampChoice.price(alcher, PLATEBODY, true))

        ItemSales.sold(PLATEBODY, System.currentTimeMillis())
        AlchemyWorth.forget(server.world)
        assertEquals(GUIDE, CampChoice.price(alcher, PLATEBODY, true))
    }

    private fun bot(vararg bank: Item, name: String = "alice", magic: Int = 70): Bot {
        val bot = server.create(name, emptyList(), bank.toList())
        `when`(bot.isBot).thenReturn(true)
        `when`(bot.skill(SKILL_MAGIC).staticLevel).thenReturn(magic)
        `when`(bot.skill(SKILL_MAGIC).level).thenReturn(magic)
        `when`(bot.personality.isDumb).thenReturn(false)
        return bot
    }

    private fun buyOffer(quantity: Int, price: Int) {
        val buyer = server.create("buyer$price", listOf(Item(COINS, quantity * price)))
        val session = server.service.open(buyer)
        session.setUp(OfferType.BUY)
        session.itemId = PLATEBODY
        session.quantity = quantity
        session.price = price
        assertTrue(session.confirm() is ExchangeResult.Placed)
        session.close()
        server.settle()
    }

    private fun stint(bot: Bot) =
        AlchemyBotScript(bot, AlchemyType.HIGH, 5.minutes, profit = true, lootOnly = true)

    private fun spare(bot: Bot) = AlchemyPolicy.spare(bot, PLATEBODY, AlchemyType.HIGH)

    private fun eligible(bot: Bot, id: Int = PLATEBODY) =
        AlchemyPolicy.eligible(bot, id, AlchemyType.HIGH, profit = true)

    @Test
    fun aBotThatMayNotUseTheExchangeAlchsAsBefore() {
        exchangeScreens(false)
        val bot = bot(Item(PLATEBODY))

        assertFalse(AlchemyWorth.covers(bot, PLATEBODY))
        assertFalse(AlchemyWorth.alchRather(bot, PLATEBODY))
        assertEquals(mapOf(PARTYHAT to 3), AlchemyKeep.retained(bot, mapOf(PARTYHAT to 3)))
        LootAlchemyScript.followTrip(bot)
        assertEquals(0, bot.scriptStack.size())
    }

    @Test
    fun whatOpenOffersBuyForMoreThanTheSpellBringsStays() {
        val bot = bot(Item(PLATEBODY, 3))
        buyOffer(2, payout.toInt() + 1_000)

        assertEquals(1L, spare(bot))
        assertTrue(eligible(bot))
    }

    @Test
    fun anItemThatBuyersTakeWholeIsNotAlched() {
        val bot = bot(Item(PLATEBODY, 3))
        buyOffer(3, payout.toInt() + 1_000)

        assertEquals(0L, spare(bot))
        assertFalse(eligible(bot))
    }

    @Test
    fun anOfferBelowWhatTheSpellBringsKeepsNothing() {
        val bot = bot(Item(PLATEBODY, 3))
        buyOffer(3, 100)

        assertEquals(3L, spare(bot))
    }

    @Test
    fun anItemThatNobodyBuysIsAlchedAlthoughItsGuidePriceIsHigher() {
        val bot = bot(Item(PLATEBODY, 1))

        assertTrue(AlchemyPolicy.margin(bot, PLATEBODY, AlchemyType.HIGH) > 0)
        assertTrue(eligible(bot))
    }

    @Test
    fun anItemThatSoldLatelyIsWorthItsGuidePrice() {
        ItemSales.sold(PLATEBODY, System.currentTimeMillis())
        val bot = bot(Item(PLATEBODY, 1))

        assertTrue(AlchemyPolicy.margin(bot, PLATEBODY, AlchemyType.HIGH) < 0)
        assertFalse(stint(bot).isEligible())
    }

    @Test
    fun aSaleOfLongAgoDoesNotCount() {
        ItemSales.sold(PLATEBODY, System.currentTimeMillis() - 4 * 24 * 60 * 60_000L)

        assertFalse(ItemSales.soldLately(PLATEBODY))
    }

    @Test
    fun aRarityKeepsItsGuidePrice() {
        assertFalse(AlchemyWorth.covers(bot(), PARTYHAT))
        assertFalse(AlchemyWorth.covers(bot(name = "bob"), NATURE))
    }

    @Test
    fun aBotWithoutRunesStillHasLootToAlchAndMayStartTheStint() {
        val bot = bot(Item(PLATEBODY, 2), Item(COINS, 100_000))

        assertTrue(AlchemyBotScript.lootGain(bot) > 0)
        assertTrue(stint(bot).isEligible())
    }

    @Test
    fun onlyABotWithHighAlchemyGetsTheHabit() {
        val low = bot(name = "low", magic = 54)
        clearInvocations(low.scriptStack)
        LootAlchemyScript.followTrip(low)
        verify(low.scriptStack, never()).push(any())

        val high = bot(name = "high", magic = 55)
        clearInvocations(high.scriptStack)
        LootAlchemyScript.followTrip(high)
        verify(high.scriptStack).push(any())
    }

    @Test
    fun aSellerBelowHighAlchemyAsksNoMoreThanAnAlcherCanPay() {
        val low = bot(name = "low", magic = 54)

        assertTrue(AlchemyWorth.alcherPrice(low, PLATEBODY)!! + NATURE_GUIDE < payout)
        assertEquals((payout - NATURE_GUIDE) * 95 / 100, BotExchangeSelling.askingPrice(low, PLATEBODY).toLong())
    }

    @Test
    fun onlyASellerThatCannotCastLeavesAPartOfTheAlchemyValue() {
        val value = BotExchangePricing.alchemyValue(bot(), PLATEBODY)

        assertEquals(value * 95 / 100, BotExchangePricing.saleFloor(bot(name = "low", magic = 54), PLATEBODY))
        assertEquals(value, BotExchangePricing.saleFloor(bot(name = "high", magic = 55), PLATEBODY))
    }

    @Test
    fun aShopThatPaysMoreThanAlchemyKeepsItsWholePrice() {
        val shop = mock(Shop::class.java)
        `when`(shop.currency).thenReturn(Currency.COINS)
        `when`(shop.npcSellers).thenReturn(listOf(mock(Shop.NpcSeller::class.java)))
        `when`(shop.computeCanSell(PLATEBODY)).thenReturn(true)
        `when`(shop.quoteSale(PLATEBODY, 1)).thenReturn(50_000)
        `when`(server.world.shops.values()).thenReturn(listOf(shop))

        assertEquals(50_000L, BotExchangePricing.saleFloor(bot(name = "low", magic = 54), PLATEBODY))
    }

    @Test
    fun aMerchantThatPaidMoreAsksWhatItPaid() {
        val merchant = bot(name = "trader", magic = 54)
        val offer = mock(ExchangeOffer::class.java)
        `when`(offer.id).thenReturn(1L)
        `when`(offer.type).thenReturn(OfferType.BUY)
        `when`(offer.itemId).thenReturn(PLATEBODY)
        `when`(offer.filled).thenReturn(2)
        `when`(offer.coins).thenReturn(120_000L)
        `when`(offer.isDone).thenReturn(true)
        BotExchangeMerchant.collected(merchant, offer)

        assertEquals(60_000L, BotExchangePricing.saleFloor(merchant, PLATEBODY))
    }

    @Test
    fun aSellerWithHighAlchemyAsksAsBefore() {
        val high = bot(name = "high", magic = 55)

        assertEquals(null, AlchemyWorth.alcherPrice(high, PLATEBODY))
        assertTrue(BotExchangeSelling.askingPrice(high, PLATEBODY) >= GUIDE * 9 / 10)
    }

    @Test
    fun anItemThatIsNotWorthAlchingOrThatSellsIsAskedForAsBefore() {
        val low = bot(name = "low", magic = 54)
        worth(ADAMANT_PLATEBODY, 100)
        ItemSales.sold(PLATEBODY, System.currentTimeMillis())

        assertEquals(null, AlchemyWorth.alcherPrice(low, ADAMANT_PLATEBODY))
        assertEquals(null, AlchemyWorth.alcherPrice(low, PLATEBODY))
    }

    private fun fighter(vararg bank: Item): Bot = bot(*bank).also { bot ->
        for (skill in 0..6) {
            `when`(bot.skill(skill).staticLevel).thenReturn(70)
            `when`(bot.skill(skill).level).thenReturn(70)
        }
    }

    @Test
    fun theBestPieceOfEachSlotAndStyleStays() {
        worth(ADAMANT_PLATEBODY, 16_640)
        worth(DHIDE_BODY, 13_480)
        val bot = fighter(Item(PLATEBODY, 3), Item(ADAMANT_PLATEBODY, 1), Item(DHIDE_BODY, 1))

        assertEquals(2L, spare(bot))
        assertEquals(1L, AlchemyPolicy.spare(bot, ADAMANT_PLATEBODY, AlchemyType.HIGH))
        assertEquals(0L, AlchemyPolicy.spare(bot, DHIDE_BODY, AlchemyType.HIGH))
    }

    @Test
    fun theWeaponsOfTheRevenantsAreBoughtByNoBot() {
        assertTrue(AlchemyWorth.noBotBuys.containsAll(listOf(8118, 8121, 8124)))
        assertTrue(EquipmentDefinition.NOT_BOT_GEAR.containsAll(AlchemyWorth.noBotBuys))
    }

    @Test
    fun whatNoBotBuysIsAlchedOrAskedAtTheAlchersPriceAlsoAfterASale() {
        AlchemyWorth.noBotBuys += PLATEBODY
        try {
            ItemSales.sold(PLATEBODY, System.currentTimeMillis())
            val caster = bot(Item(PLATEBODY, 1), name = "caster", magic = 55)
            val seller = bot(Item(PLATEBODY, 1), name = "seller", magic = 54)

            assertTrue(stint(caster).isEligible())
            assertEquals(0, BotExchangeSelling.askingPrice(caster, PLATEBODY))
            assertEquals((payout - NATURE_GUIDE) * 95 / 100,
                BotExchangeSelling.askingPrice(seller, PLATEBODY).toLong())
        } finally {
            AlchemyWorth.noBotBuys -= PLATEBODY
        }
    }

    @Test
    fun aToolIsKeptForTheLevelOfItsWorkHoweverWeakTheBot() {
        worth(RUNE_PICKAXE, 32_000)
        val miner = bot(Item(RUNE_PICKAXE, 1))
        `when`(miner.skill(SKILL_MINING).staticLevel).thenReturn(60)

        assertEquals(1, AlchemyKeep.kept(miner)[RUNE_PICKAXE])
    }

    @Test
    fun whatCanBeWornTodayStaysBesideTheBetterPieceOfAFewLevelsOn() {
        val bot = bot(Item(PLATEBODY, 1), Item(ADAMANT_PLATEBODY, 1))
        for (skill in 0..6) {
            `when`(bot.skill(skill).staticLevel).thenReturn(35)
            `when`(bot.skill(skill).level).thenReturn(35)
        }

        val kept = AlchemyKeep.kept(bot)

        assertEquals(1, kept[PLATEBODY])
        assertEquals(1, kept[ADAMANT_PLATEBODY])
    }

    @Test
    fun theBestAxeAndWhatAFightNeedsStay() {
        worth(RUNE_AXE, 12_800)
        worth(MIRROR_SHIELD, 5_000)
        val kept = AlchemyKeep.kept(fighter(Item(RUNE_AXE, 2), Item(MIRROR_SHIELD, 2)))

        assertEquals(1, kept[RUNE_AXE])
        assertEquals(1, kept[MIRROR_SHIELD])
    }
}
