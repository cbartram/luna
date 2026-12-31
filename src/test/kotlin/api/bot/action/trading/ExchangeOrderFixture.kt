package api.bot.action.trading

import io.luna.game.model.item.shop.ShopManager
import org.junit.jupiter.api.Assertions.assertNotNull
import com.google.common.collect.ImmutableSet
import io.luna.game.model.def.WantedItemDefinition
import io.luna.game.model.mob.overlay.AbstractOverlaySet
import api.bot.script.InventoryProductionFixtures
import api.predef.*
import engine.exchange.ExchangeOffersInterface
import engine.exchange.ExchangeResult
import engine.exchange.ExchangeWorld
import engine.exchange.Items
import engine.exchange.Items.COINS
import engine.exchange.Items.LOGS
import engine.exchange.Items.LOGS_NOTE
import engine.exchange.OfferType
import game.bot.scripts.trading.TradeBotScript
import io.luna.util.parser.impl.ImportedWidgets
import io.luna.game.model.World
import io.luna.game.model.item.Item
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.item.economy.ItemPriceData
import io.luna.game.model.item.economy.WorldEconomy
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.io.TempDir
import org.mockito.Mockito.CALLS_REAL_METHODS
import org.mockito.Mockito.anyInt
import org.mockito.Mockito.anyLong
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockStatic
import org.mockito.Mockito.`when`
import java.nio.file.Path

/**
 * A server with a real exchange for the tests of work for its buy offers. Every item has a guide price of [GUIDE].
 *
 * @author cbartram
 */
internal abstract class ExchangeOrderFixture {

    companion object {
        const val GUIDE = 100L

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

    lateinit var server: ExchangeWorld

    private val economy = mock(WorldEconomy::class.java)
    private val originalEconomy = world.economy
    private val identities = ArrayList<String>()
    private var others = 0

    @AfterEach
    fun cleanUp() {
        identities.forEach(NativeOutputDemand::release)
        identities.clear()
        `when`(world.economy).thenReturn(originalEconomy)
    }

    /** Runs [check] as with a cache that has the screens of the exchange. */
    fun exchange(check: () -> Unit) {
        server = ExchangeWorld(folder.resolve("w${others++}"))
        mockStatic(ImportedWidgets::class.java, CALLS_REAL_METHODS).use { widgets ->
            widgets.`when`<Boolean> { ImportedWidgets.isInCache(ExchangeOffersInterface.SCREEN) }.thenReturn(true)
            widgets.`when`<Boolean> { ImportedWidgets.isInCache(ExchangeOffersInterface.ITEMS) }.thenReturn(true)
            check()
        }
    }

    fun identity(name: String): String = "orders-$name-${System.nanoTime()}".also(identities::add)

    /** A bot that seeks profit, unless [merchant] is false. */
    fun bot(name: String = "alice", merchant: Boolean = true, vararg bank: Item): Bot {
        val bot = server.create(name, emptyList())
        `when`(bot.isBot).thenReturn(true)
        `when`(bot.usernameHash).thenReturn(name.hashCode().toLong())
        `when`(bot.preferences.isMerchant).thenReturn(merchant)
        `when`(economy.getPrice(anyInt())).thenReturn(GUIDE)
        `when`(economy.getRealPrice(anyInt())).thenReturn(GUIDE.toDouble())
        `when`(economy.peekPrice(anyInt())).thenReturn(GUIDE)
        // Shops read the guide price from the price list, which has one price for every item here.
        val prices = mock(Map::class.java) as Map<Int, ItemPriceData>
        `when`(prices[anyInt()]).thenReturn(ItemPriceData(LOGS, GUIDE.toDouble(), GUIDE.toDouble(), 1L, 1L))
        `when`(economy.prices).thenReturn(prices)
        `when`(world.economy).thenReturn(economy)
        `when`(server.world.shops).thenReturn(ShopManager())
        `when`(server.world.economy).thenReturn(economy)
        `when`(bot.world.botManager.scheduleService.getLogoutRequest(anyLong())).thenReturn(null)
        val overlays = AbstractOverlaySet(bot)
        `when`(bot.overlays).thenReturn(overlays)
        InventoryProductionFixtures.bank(bot, *bank)
        return bot
    }

    /** An offer of [owner], or of a player of its own. */
    fun offer(type: OfferType, id: Int, quantity: Int, price: Int,
              owner: Bot = bot("other${others++}", merchant = false)): Bot {
        val given = if (type == OfferType.BUY) Item(COINS, quantity * price) else
            Item(if (id == LOGS) LOGS_NOTE else id, quantity)
        InventoryProductionFixtures.inventory(owner, given)
        val session = server.service.open(owner)
        session.setUp(type)
        session.itemId = id
        session.quantity = quantity
        session.price = price
        check(session.confirm() is ExchangeResult.Placed)
        session.close()
        server.settle()
        return owner
    }

    fun buyOffer(quantity: Int, price: Int, owner: Bot? = null): Bot =
        if (owner == null) offer(OfferType.BUY, LOGS, quantity, price)
        else offer(OfferType.BUY, LOGS, quantity, price, owner)

    fun nextTick(world: World = server.world, tick: Long) {
        `when`(world.currentTick).thenReturn(tick)
    }

    /** A bot on a trading spot of the square who asks by hand for an item. */
    fun handBuyer(id: Int, price: Int, quantity: Int): TradeBotScript {
        val market = BotMarketplace.VARROCK
        val buyer = bot("hand${others++}", merchant = false)
        `when`(buyer.position).thenReturn(market.arrival)
        `when`(buyer.preferences.getWantedItem(id)).thenReturn(WantedItemDefinition(id, -1, 100_000, -1, -1,
            WantedItemDefinition.WantedItemPriority.HIGH, ImmutableSet.of()))
        InventoryProductionFixtures.inventory(buyer, Item(COINS, 100_000))
        val script = InventoryProductionFixtures.active(TradeBotScript(buyer, BotTradePurpose.BUY, market,
            purchaseTarget = Item(id, quantity), purchasePrice = price.toLong(),
            purchaseDeadline = System.currentTimeMillis() + 600_000L, asking = true))
        `when`(buyer.scriptStack.current()).thenReturn(script)
        fun set(name: String, value: Any) =
            TradeBotScript::class.java.getDeclaredField(name).apply { isAccessible = true }.set(script, value)
        set("prepared", true)
        set("carriedOffer", mapOf(COINS to 100_000))
        set("expected", listOf(BotTradeItem(Item(id, quantity), price.toLong(), BotTradePurpose.BUY, buyer)))
        assertNotNull(market.reserveTradingSpot(script))
        return script
    }
}
