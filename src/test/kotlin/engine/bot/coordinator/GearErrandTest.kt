package engine.bot.coordinator

import api.bot.action.trading.BotTradeIntentions
import java.lang.ref.WeakReference
import api.bot.action.BotExchangeStock
import org.mockito.Mockito.mockStatic
import org.mockito.Mockito.CALLS_REAL_METHODS
import io.luna.util.parser.impl.ImportedWidgets
import engine.exchange.ExchangeOffersInterface
import engine.exchange.ExchangeService
import api.bot.action.trading.BotExchangeBook
import engine.bot.gear.BotEquipmentPreferences
import api.bot.action.trading.BotGearDemand
import api.bot.script.BotScript
import api.bot.script.InventoryProductionFixtures
import api.predef.SKILL_MAGIC
import api.predef.world
import game.bot.scripts.LogoutBotScript
import game.bot.scripts.trading.ObtainGearBotScript
import io.luna.game.model.World
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Item
import io.luna.game.model.item.economy.WorldEconomy
import io.luna.game.model.item.shop.BuyPolicy
import io.luna.game.model.item.shop.Currency
import io.luna.game.model.item.shop.RestockPolicy
import io.luna.game.model.item.shop.Shop
import io.luna.game.model.item.shop.ShopManager
import io.luna.game.model.mob.bot.Bot
import api.bot.action.BotShopClaims
import api.bot.action.BotSupplySources
import io.luna.game.model.mob.bot.brain.BotActivity
import io.luna.game.model.mob.bot.brain.BotPkPreference
import io.luna.game.model.mob.bot.script.BotScriptManager
import io.luna.game.model.mob.attr.AttributeMap
import io.luna.game.model.mob.bot.script.BotScriptStack
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockingDetails
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.`when`

/**
 * A gear errand runs before the activity it was chosen for, in the same session.
 *
 * @author cbartram
 */
internal class GearErrandTest {

    companion object {
        private const val IRON_SCIMITAR = 1323
        private const val COINS = 995

        @JvmStatic
        @BeforeAll
        fun fixtures() = InventoryProductionFixtures.initializeCombat()
    }

    private val originalEconomy = world.economy
    private val originalShops = world.shops
    private val economy = mock(WorldEconomy::class.java)

    @BeforeEach
    fun economy() {
        `when`(economy.getPrice(anyInt())).thenReturn(100L)
        `when`(economy.getRealPrice(anyInt())).thenReturn(100.0)
        `when`(economy.peekPrice(anyInt())).thenReturn(100L)
        `when`(world.economy).thenReturn(economy)
        `when`(world.shops).thenReturn(ShopManager())
    }

    @AfterEach
    fun restore() {
        `when`(world.economy).thenReturn(originalEconomy)
        `when`(world.shops).thenReturn(originalShops)
    }

    private fun bot(coins: Int): Bot {
        val bot = InventoryProductionFixtures.bot()
        `when`(bot.isBot).thenReturn(true)
        `when`(bot.username).thenReturn("errand")
        `when`(bot.asPlr()).thenReturn(bot)
        val stack = BotScriptStack(bot, mock(BotScriptManager::class.java))
        `when`(bot.scriptStack).thenReturn(stack)
        if (coins > 0) InventoryProductionFixtures.bank(bot, Item(COINS, coins))
        return bot
    }

    private fun wantsWeapon(bot: Bot, price: Long) {
        val slot = "gear:${BotEquipmentPreferences.planningPurpose(bot).name}:${Equipment.WEAPON}"
        `when`(economy.getPrice(IRON_SCIMITAR)).thenReturn(price)
        BotGearDemand.record(bot, slot, IRON_SCIMITAR, listOf(IRON_SCIMITAR), spendingLimit = 0)
    }

    @Test
    fun theActivityWaitsBehindTheErrandAndStartsAfterIt() {
        val bot = bot(coins = 0)
        val errand = mock(BotScript::class.java)
        val asked = mutableListOf<BotScript?>()

        AfterErrandScript.startAfter(bot, errand) { asked += it }

        val scripts = bot.scriptStack.scripts
        assertEquals(2, scripts.size)
        assertSame(errand, scripts.first(), "the errand runs first")
        assertTrue(asked.isEmpty(), "the activity is not planned before the errand")

        val after = scripts.last() as AfterErrandScript
        assertTrue(runBlocking { after.run() }, "it is over once the activity is pushed")
        assertEquals(listOf<BotScript?>(after), asked)
    }

    @Test
    fun withoutAnErrandTheActivityStartsAtOnce() {
        val bot = bot(coins = 0)
        val asked = mutableListOf<BotScript?>()

        AfterErrandScript.startAfter(bot, null) { asked += it }

        assertEquals(1, asked.size)
        assertNull(asked.single())
        assertEquals(0, bot.scriptStack.size())
    }

    @Test
    fun aLogoutQueuedDuringTheErrandStopsThePlan() {
        val bot = bot(coins = 0)
        val asked = mutableListOf<BotScript?>()
        AfterErrandScript.startAfter(bot, mock(BotScript::class.java)) { asked += it }
        val after = bot.scriptStack.scripts.last() as AfterErrandScript
        bot.scriptStack.push(mock(LogoutBotScript::class.java))

        assertTrue(runBlocking { after.run() })

        assertTrue(asked.isEmpty())
    }

    @Test
    fun aPkOutingStartsBehindItsErrandWhileOtherWorkStillBlocksOne() {
        val bot = bot(coins = 0)
        val pk = mock(BotPkPreference::class.java, RETURNS_DEEP_STUBS)
        `when`(bot.preferences.pk).thenReturn(pk)
        `when`(bot.preferences.canChooseActivity(BotActivity.PKING)).thenReturn(true)
        val after = AfterErrandScript(bot) {}
        bot.scriptStack.push(after)

        assertNotNull(PkingCoordinator.getScript(bot, after = after))
        assertNull(PkingCoordinator.getScript(bot), "a script that is not the caller blocks an outing")
    }

    /**
     * Gives the bot a world of its own with one shop that stocks the scimitar and a seller it has a way to, so that
     * the errand it finds is always the same visit to that shop.
     */
    private fun sells(bot: Bot, item: Int) {
        val sellerWorld = mock(World::class.java, RETURNS_DEEP_STUBS)
        val shops = ShopManager()
        `when`(sellerWorld.shops).thenReturn(shops)
        `when`(sellerWorld.economy).thenReturn(economy)
        `when`(bot.world).thenReturn(sellerWorld)
        val shop = Shop(sellerWorld, "Scimitar fixture", RestockPolicy.DEFAULT, BuyPolicy.ALL, Currency.COINS)
        check(shop.items.add(Item(item, 10)))
        shop.registerNpcSeller(Shop.NpcSeller(522, 2, null, null))
        shops.register(shop)
        `when`(bot.actionHandler.shop.shopDistance(shop)).thenReturn(1L)
        `when`(bot.actionHandler.shop.routed(shop)).thenReturn(true)
    }

    @Test
    fun theStockThatOthersAreOnTheirWayForIsNotSoldTwice() {
        val first = bot(coins = 100_000)
        sells(first, IRON_SCIMITAR)
        val second = bot(coins = 100_000)
        val sellers = first.world
        `when`(second.world).thenReturn(sellers)
        `when`(second.actionHandler.shop.routed(sellers.shops.values().single())).thenReturn(true)

        assertEquals(10, BotShopClaims.quote(second, IRON_SCIMITAR, 10)?.quantity)
        BotShopClaims.claim(first, IRON_SCIMITAR, 9)
        assertEquals(1, BotShopClaims.quote(second, IRON_SCIMITAR, 10)?.quantity)
        BotShopClaims.claim(first, IRON_SCIMITAR, 10)
        assertNull(BotShopClaims.quote(second, IRON_SCIMITAR, 1))
        BotShopClaims.release(first, IRON_SCIMITAR)
        assertEquals(1, BotShopClaims.quote(second, IRON_SCIMITAR, 1)?.quantity)
    }

    @Test
    fun anErrandForUpgradesPaysATenthOverTheQuoteAsOthersBuyFromTheSameStock(): Unit = runBlocking {
        val bot = bot(coins = 100_000)
        sells(bot, IRON_SCIMITAR)
        wantsWeapon(bot, 100)
        val quoted = BotSupplySources.reachableQuote(bot, IRON_SCIMITAR, 1)!!.totalCoins

        ObtainGearBotScript(bot, listOf(IRON_SCIMITAR)).run()

        val purchase = mockingDetails(bot.actionHandler.shop).invocations
            .single { it.method.name.startsWith("obtainWantedItems") }
        assertEquals(mapOf(IRON_SCIMITAR to quoted + quoted / 10), purchase.arguments[2])
    }

    @Test
    fun anErrandThatEndsWithoutAPurchaseKeepsNoStockFromOthers(): Unit = runBlocking {
        val bot = bot(coins = 0)
        val other = bot(coins = 0)
        val sellers = bot.world
        `when`(other.world).thenReturn(sellers)
        BotShopClaims.claim(bot, IRON_SCIMITAR, 1)

        ObtainGearBotScript(bot, listOf(IRON_SCIMITAR), 1).finish()

        assertEquals(0, BotShopClaims.claimed(other, IRON_SCIMITAR))
    }

    @Test
    fun aCombatSessionKeepsTheFightBehindItsGearErrand() {
        val bot = bot(coins = 100_000)
        wantsWeapon(bot, 100L)
        sells(bot, IRON_SCIMITAR)

        CombatCoordinator(false).accept(bot)

        val scripts = bot.scriptStack.scripts
        assertEquals(2, scripts.size, scripts.map { it.javaClass.simpleName }.toString())
        assertTrue(scripts.first() is ObtainGearBotScript, "the errand runs first")
        assertTrue(scripts.last() is AfterErrandScript, "the fight is planned after it")
    }

    @Test
    fun theAlchemyHabitIsNotQueuedAheadOfAFightThatWaitsForItsErrand() {
        val bot = bot(coins = 100_000)
        `when`(bot.skill(SKILL_MAGIC).staticLevel).thenReturn(70)
        `when`(bot.preferences.pk).thenReturn(null)
        `when`(bot.attributes()).thenReturn(AttributeMap())
        wantsWeapon(bot, 100L)
        sells(bot, IRON_SCIMITAR)
        // The habit only comes to a bot that may use the exchange.
        val exchange = mock(ExchangeService::class.java)
        `when`(exchange.isEnabled).thenReturn(true)
        val originalExchange = bot.world.exchange
        `when`(bot.world.exchange).thenReturn(exchange)
        forgetScreens()
        try {
            mockStatic(ImportedWidgets::class.java, CALLS_REAL_METHODS).use { widgets ->
                widgets.`when`<Boolean> { ImportedWidgets.isInCache(ExchangeOffersInterface.SCREEN) }.thenReturn(true)
                widgets.`when`<Boolean> { ImportedWidgets.isInCache(ExchangeOffersInterface.ITEMS) }.thenReturn(true)
                assertTrue(BotExchangeBook.open(bot))
                // A demand of the bot keeps the scimitar on its list with an open exchange too.
                BotTradeIntentions.recordSupplies(bot, listOf(Item(IRON_SCIMITAR)), stockTarget = 1)

                CombatCoordinator(false).accept(bot)

                val scripts = bot.scriptStack.scripts
                assertEquals(2, scripts.size, scripts.map { it.javaClass.simpleName }.toString())
                assertTrue(scripts.last() is AfterErrandScript, "the habit waits until the fight is planned")
            }
        } finally {
            `when`(bot.world.exchange).thenReturn(originalExchange)
            forgetScreens()
        }
    }

    /** The exchange screens are looked up once for each world, and these tests share theirs. */
    private fun forgetScreens() {
        BotExchangeStock::class.java.getDeclaredField("checked").apply { isAccessible = true }
            .set(null, WeakReference<World>(null))
    }
}
