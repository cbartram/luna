package engine.bot.coordinator

import api.bot.action.trading.BotMerchantCapital
import api.bot.action.trading.BotOwnPrices
import api.bot.action.trading.BotTradeBuyingPolicy
import api.bot.action.trading.BotTradeIntentions
import api.bot.script.InventoryProductionFixtures
import api.predef.world
import engine.exchange.ExchangeService
import io.luna.game.model.def.WantedItemDefinition
import io.luna.game.model.def.WantedItemDefinition.WantedItemPriority
import io.luna.game.model.item.Item
import io.luna.game.model.item.economy.ItemPriceData
import io.luna.game.model.item.economy.WorldEconomy
import io.luna.game.model.item.shop.ShopManager
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.brain.BotBrain
import io.luna.game.model.mob.bot.script.BotScriptStack
import io.luna.game.model.mob.overlay.AbstractOverlaySet
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.Mockito.CALLS_REAL_METHODS
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockStatic
import org.mockito.Mockito.mockingDetails
import org.mockito.Mockito.`when`
import java.util.concurrent.ThreadLocalRandom

/**
 * With a closed Grand Exchange, the coordinator and the brain of a bot choose as they did before bots sold there, and
 * draw the same random numbers in the same order. [EXPECTED] was written by this test on the sources without the
 * selling and buying of bots: for each seed what went on the stack, how many numbers were drawn and a hash of their
 * kinds, and for a bot with wants also what it shops for. The lines of merchants, with what they count as their capital,
 * were written by it on the sources without the trading of merchants on the exchange.
 *
 * @author cbartram
 */
internal class BotExchangeClosedChoicesTest {

    companion object {
        private const val SEEDS = 12
        private const val LOGS = 1511
        private const val COINS = 995
        private const val FEATHERS = 314
        private const val COAL = 453

        private val EXPECTED = listOf(
            "coordinator 1 TradeBotScript/SELL  11 66941479",
            "coordinator 2 TradeBotScript/BUY  38 1214390334",
            "coordinator 3 TradeBotScript/SELL  21 1216084775",
            "coordinator 4 TradeBotScript/BUY  38 1214390334",
            "coordinator 5 TradeBotScript/SELL  11 66941479",
            "coordinator 6 TradeBotScript/BUY  38 1214390334",
            "coordinator 7 TradeBotScript/SELL  11 66941479",
            "coordinator 8 TradeBotScript/BUY  38 1214390334",
            "coordinator 9 TradeBotScript/SELL  21 1216084775",
            "coordinator 10 TradeBotScript/BUY  38 1214390334",
            "coordinator 11 TradeBotScript/SELL  11 66941479",
            "coordinator 12 TradeBotScript/BUY  38 1214390334",
            "brain 1 ProgressiveScript  0 0",
            "brain 2 ProgressiveScript  0 0",
            "brain 3 ProgressiveScript  1 -1697992540",
            "brain 4 ProgressiveScript  0 0",
            "brain 5 ProgressiveScript  0 0",
            "brain 6 ProgressiveScript  1 -1697992540",
            "brain 7 ProgressiveScript  0 0",
            "brain 8 ProgressiveScript  0 0",
            "brain 9 ProgressiveScript  1 -1697992540",
            "brain 10 ProgressiveScript  0 0",
            "brain 11 ProgressiveScript  0 0",
            "brain 12 ProgressiveScript  1 -1697992540",
            "wanting 1   0 0 [453x5,314x500 500]",
            "wanting 2   0 0 [453x5,314x500,315x28 500]",
            "wanting 3   0 0 [453x5,314x500 500]",
            "wanting 4   0 0 [453x5,314x500,347x28 500]",
            "wanting 5   0 0 [453x5,314x500 500]",
            "wanting 6   0 0 [453x5,314x500,315x14 500]",
            "wanting 7   0 0 [453x5,314x500 500]",
            "wanting 8   0 0 [453x5,314x500,315x28 500]",
            "wanting 9   0 0 [453x5,314x500 500]",
            "wanting 10   0 0 [453x5,314x500,319x28 500]",
            "wanting 11   0 0 [453x5,314x500 500]",
            "wanting 12   0 0 [453x5,314x500,315x14 500]",
            "selling 1 TradeBotScript/SELL  8 433267999",
            "selling 2 TradeBotScript/SELL  8 433267999",
            "selling 3 TradeBotScript/SELL  8 433267999",
            "selling 4 TradeBotScript/SELL  8 433267999",
            "selling 5 TradeBotScript/SELL  8 433267999",
            "selling 6 TradeBotScript/SELL  8 433267999",
            "selling 7 TradeBotScript/SELL  8 433267999",
            "selling 8 TradeBotScript/SELL  8 433267999",
            "selling 9 TradeBotScript/SELL  8 433267999",
            "selling 10 TradeBotScript/SELL  8 433267999",
            "selling 11 TradeBotScript/SELL  8 433267999",
            "selling 12 TradeBotScript/SELL  8 433267999",
            "buying 1 TradeBotScript/SELL  11 66941479",
            "buying 2 TradeBotScript/SELL  11 66941479",
            "buying 3 TradeBotScript/BUY  12 -1458409666",
            "buying 4 TradeBotScript/SELL  12 -1458409666",
            "buying 5 TradeBotScript/SELL  11 66941479",
            "buying 6 TradeBotScript/SELL  14 619096318",
            "buying 7 TradeBotScript/SELL  12 -1458409666",
            "buying 8 TradeBotScript/SELL  11 66941479",
            "buying 9 TradeBotScript/SELL  13 -1746360537",
            "buying 10 TradeBotScript/SELL  12 -1458409666",
            "buying 11 TradeBotScript/SELL  11 66941479",
            "buying 12 TradeBotScript/SELL  12 -1458409666",
            "merchant 1   17 431163556 [0 500 0 false]",
            "merchant 2 TradeBotScript/MERCHANT_BUY  21 -1760972697 [50000 500 12125 false]",
            "merchant 3   17 431163556 [0 500 0 false]",
            "merchant 4 TradeBotScript/MERCHANT_BUY  21 -1760972697 [50000 500 12125 false]",
            "merchant 5   17 431163556 [0 500 0 false]",
            "merchant 6 TradeBotScript/MERCHANT_BUY  21 -1760972697 [50000 500 12125 false]",
            "merchant 7   17 431163556 [0 500 0 false]",
            "merchant 8 TradeBotScript/MERCHANT_BUY  21 -1760972697 [50000 500 12125 false]",
            "merchant 9   17 431163556 [0 500 0 false]",
            "merchant 10 TradeBotScript/MERCHANT_BUY  21 -1760972697 [50000 500 12125 false]",
            "merchant 11   17 431163556 [0 500 0 false]",
            "merchant 12 TradeBotScript/MERCHANT_BUY  21 -1760972697 [50000 500 12125 false]",
            "merchantSelling 1 TradeBotScript/MERCHANT_SELL  16 -1247017377 [0 100500 0 false]",
            "merchantSelling 2 TradeBotScript/MERCHANT_SELL  16 -1247017377 [50000 100500 0 false]",
            "merchantSelling 3 TradeBotScript/MERCHANT_SELL  16 -1247017377 [0 100500 0 false]",
            "merchantSelling 4 TradeBotScript/MERCHANT_SELL  16 -1247017377 [50000 100500 0 false]",
            "merchantSelling 5 TradeBotScript/MERCHANT_SELL  16 -1247017377 [0 100500 0 false]",
            "merchantSelling 6 TradeBotScript/MERCHANT_SELL  16 -1247017377 [50000 100500 0 false]",
            "merchantSelling 7 TradeBotScript/MERCHANT_SELL  16 -1247017377 [0 100500 0 false]",
            "merchantSelling 8 TradeBotScript/MERCHANT_SELL  16 -1247017377 [50000 100500 0 false]",
            "merchantSelling 9 TradeBotScript/MERCHANT_SELL  16 -1247017377 [0 100500 0 false]",
            "merchantSelling 10 TradeBotScript/MERCHANT_SELL  16 -1247017377 [50000 100500 0 false]",
            "merchantSelling 11 TradeBotScript/MERCHANT_SELL  16 -1247017377 [0 100500 0 false]",
            "merchantSelling 12 TradeBotScript/MERCHANT_SELL  16 -1247017377 [50000 100500 0 false]"
        )

        @JvmStatic
        @BeforeAll
        fun fixtures() = InventoryProductionFixtures.initializeCombat()
    }

    private val originalEconomy = world.economy
    private val originalShops = world.shops

    @BeforeEach
    fun closedExchange() {
        val economy = mock(WorldEconomy::class.java)
        `when`(economy.getPrice(anyInt())).thenReturn(100L)
        `when`(economy.getRealPrice(anyInt())).thenReturn(100.0)
        `when`(economy.peekPrice(anyInt())).thenReturn(100L)
        `when`(world.economy).thenReturn(economy)
        val exchange = mock(ExchangeService::class.java)
        `when`(world.exchange).thenReturn(exchange)
        // Other test classes leave shops behind, which would change what a bot can go shopping for.
        `when`(world.shops).thenReturn(ShopManager())
    }

    @AfterEach
    fun restore() {
        `when`(world.economy).thenReturn(originalEconomy)
        `when`(world.exchange).thenReturn(null)
        `when`(world.shops).thenReturn(originalShops)
    }

    /** Every number that the code under test draws comes from [seed], and is noted in [draws]. */
    private fun seeded(seed: Long, draws: MutableList<String>, run: () -> Unit) {
        val choices = java.util.Random(seed)
        // Trading spots are shuffled once and kept for later tests, so how often that happens is not a choice.
        val spots = java.util.Random(seed)
        val random = mock(ThreadLocalRandom::class.java) { call ->
            val name = call.method.name
            val arguments = call.arguments
            val shuffling = Throwable().stackTrace.any { "BotMarketplaceSpotPool" in it.className }
            val source = if (shuffling) spots else choices
            val value: Any = when {
                call.method.returnType == java.lang.Integer.TYPE -> when (arguments.size) {
                    0 -> source.nextInt()
                    1 -> source.nextInt(arguments[0] as Int)
                    else -> (arguments[0] as Int) + source.nextInt((arguments[1] as Int) - (arguments[0] as Int))
                }

                call.method.returnType == java.lang.Double.TYPE -> when (arguments.size) {
                    0 -> source.nextDouble()
                    1 -> source.nextDouble() * (arguments[0] as Double)
                    else -> (arguments[0] as Double) +
                        source.nextDouble() * ((arguments[1] as Double) - (arguments[0] as Double))
                }

                call.method.returnType == java.lang.Boolean.TYPE -> source.nextBoolean()
                call.method.returnType == java.lang.Long.TYPE -> Math.floorMod(source.nextLong(),
                    if (arguments.isEmpty()) Long.MAX_VALUE else arguments.last() as Long)

                call.method.returnType == java.lang.Float.TYPE -> source.nextFloat()
                else -> error("No seeded answer for $name")
            }
            if (!shuffling) draws += name
            value
        }
        mockStatic(ThreadLocalRandom::class.java, CALLS_REAL_METHODS).use { statics ->
            statics.`when`<ThreadLocalRandom> { ThreadLocalRandom.current() }.thenReturn(random)
            run()
        }
    }

    private fun bot(seed: Int): Bot {
        val bot = InventoryProductionFixtures.bot()
        `when`(bot.asPlr()).thenReturn(bot)
        `when`(bot.username).thenReturn("closed$seed")
        `when`(bot.usernameHash).thenReturn(seed.toLong())
        `when`(bot.isBot).thenReturn(true)
        `when`(bot.personality.isDumb).thenReturn(seed % 3 == 0)
        `when`(bot.preferences.isMerchant).thenReturn(false)
        InventoryProductionFixtures.bank(bot, Item(LOGS, 500))
        if (seed % 2 == 0) InventoryProductionFixtures.bank(bot, Item(COINS, 50_000))
        `when`(bot.scriptStack).thenReturn(mock(BotScriptStack::class.java))
        return bot
    }

    /** The scripts that were put on the stack of the bot. */
    private fun pushed(bot: Bot): String = mockingDetails(bot.scriptStack).invocations
        .filter { it.method.name.startsWith("push") || it.method.name.startsWith("softPush") }
        .joinToString("+") { described(it.arguments[0]) }

    private fun described(script: Any): String = script.javaClass.simpleName + listOf("purpose", "market")
        .mapNotNull { name -> script.javaClass.declaredFields.find { it.name == name } }
        .joinToString("") { it.isAccessible = true; "/" + it.get(script) }

    private fun choice(seed: Int, decide: (Bot) -> Unit): String {
        val bot = bot(seed)
        val draws = ArrayList<String>()
        var failure = ""
        seeded(seed.toLong(), draws) {
            try {
                decide(bot)
            } catch (e: Exception) {
                failure = e.javaClass.simpleName + " " + e.message + " " + e.stackTrace.take(3).joinToString()
            }
        }
        return "$seed ${pushed(bot)} $failure ${draws.size} ${draws.joinToString(",").hashCode()}"
    }

    /**
     * A bot with wants of several kinds: what it goes shopping for, and that it makes no errand. What the coordinator
     * chooses with wants depends on the classes that ran before, so only the bots without any ask it.
     */
    private fun wanting(seed: Int): String {
        var shopping = ""
        val line = choice(seed) { bot ->
            // Which equipment a bot would shop for depends on what other test classes have loaded, so it wants none.
            `when`(bot.preferences.isSkiller).thenReturn(true)
            `when`(bot.preferences.explicitWantedItemTargets).thenReturn(mapOf(COAL to 5))
            val coal = WantedItemDefinition(COAL, -1, 5, -1, -1, WantedItemPriority.HIGH,
                WantedItemDefinition.DEFAULT_TAGS)
            `when`(bot.preferences.getExplicitWantedItem(COAL)).thenReturn(coal)
            BotTradeIntentions.recordStockTarget(bot, FEATHERS, 500)
            BotTradeIntentions.requestFood(bot)
            shopping = BotTradeIntentions.purchases(bot).joinToString(",") { "${it.id}x${it.target}" } + " " +
                BotTradeBuyingPolicy.demand(bot, FEATHERS)?.target
            MerchantingCoordinator.exchangeErrand(bot)?.let { bot.scriptStack.push(it) }
        }
        return "$line [$shopping]"
    }

    /** A bot that wants coal, with its choice of a market trip. */
    private fun buying(seed: Int): String = choice(seed) { bot ->
        `when`(bot.preferences.isSkiller).thenReturn(true)
        `when`(bot.preferences.explicitWantedItemTargets).thenReturn(mapOf(COAL to 500))
        val coal = WantedItemDefinition(COAL, -1, 500, -1, -1, WantedItemPriority.HIGH,
            WantedItemDefinition.DEFAULT_TAGS)
        `when`(bot.preferences.getExplicitWantedItem(COAL)).thenReturn(coal)
        MerchantingCoordinator.accept(bot)
    }

    /**
     * A merchant with stock, and with coins for every other seed, with its choice and what it counts as its capital
     * afterwards. It has sold logs by hand, which a merchant of an open exchange remembers a price from.
     */
    private fun merchant(seed: Int, decide: (Bot) -> Unit): String {
        var capital = ""
        val line = choice(seed) { bot ->
            `when`(bot.preferences.isMerchant).thenReturn(true)
            val overlays = AbstractOverlaySet(bot)
            `when`(bot.overlays).thenReturn(overlays)
            // What other test classes load would otherwise set the guide price that the capital is counted at.
            val logs = mock(ItemPriceData::class.java)
            ItemPriceData::class.java.getField("price").apply { isAccessible = true }.set(logs, 1.0)
            `when`(world.economy.prices).thenReturn(mapOf(LOGS to logs, FEATHERS to logs))
            BotOwnPrices.remember(bot, mapOf(LOGS to 10), mapOf(COINS to 1_200))
            decide(bot)
            val balance = BotMerchantCapital.snapshot(bot)
            capital = "${balance.coins} ${balance.exposure} ${balance.electiveCoins} ${balance.busy}"
        }
        return "$line [$capital]"
    }

    @Test
    fun aClosedExchangeChangesNoChoiceOfTheCoordinatorOrTheBrain() {
        val choices = (1..SEEDS).map { seed -> "coordinator " + choice(seed) { MerchantingCoordinator.accept(it) } } +
            (1..SEEDS).map { seed ->
                "brain " + choice(seed) {
                    BotBrain().process(it)?.accept(it)
                }
            } +
            (1..SEEDS).map { seed -> "wanting " + wanting(seed) } +
            (1..SEEDS).map { seed ->
                "selling " + choice(seed) { bot ->
                    MerchantingCoordinator.getSellingScript(bot)?.let { bot.scriptStack.push(it) }
                }
            } +
            (1..SEEDS).map { seed -> "buying " + buying(seed) } +
            (1..SEEDS).map { seed -> "merchant " + merchant(seed) { MerchantingCoordinator.accept(it) } } +
            (1..SEEDS).map { seed ->
                "merchantSelling " + merchant(seed) { bot ->
                    // Enough of them that it is worth a trip.
                    InventoryProductionFixtures.bank(bot, Item(FEATHERS, 100_000))
                    MerchantingCoordinator.getSellingScript(bot)?.let { bot.scriptStack.push(it) }
                    MerchantingCoordinator.exchangeErrand(bot)?.let { bot.scriptStack.push(it) }
                }
            }

        assertEquals(EXPECTED, choices)
    }
}
