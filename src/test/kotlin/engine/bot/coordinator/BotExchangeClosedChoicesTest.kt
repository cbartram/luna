package engine.bot.coordinator

import api.bot.script.InventoryProductionFixtures
import api.predef.world
import engine.exchange.ExchangeService
import io.luna.game.model.item.Item
import io.luna.game.model.item.economy.WorldEconomy
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.brain.BotBrain
import io.luna.game.model.mob.bot.script.BotScriptStack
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
 * selling of bots: for each seed what went on the stack, how many numbers were drawn and a hash of their kinds.
 *
 * @author cbartram
 */
internal class BotExchangeClosedChoicesTest {

    companion object {
        private const val SEEDS = 12
        private const val LOGS = 1511
        private const val COINS = 995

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
            "brain 12 ProgressiveScript  1 -1697992540"
        )

        @JvmStatic
        @BeforeAll
        fun fixtures() = InventoryProductionFixtures.initializeCombat()
    }

    private val originalEconomy = world.economy

    @BeforeEach
    fun closedExchange() {
        val economy = mock(WorldEconomy::class.java)
        `when`(economy.getPrice(anyInt())).thenReturn(100L)
        `when`(economy.getRealPrice(anyInt())).thenReturn(100.0)
        `when`(economy.peekPrice(anyInt())).thenReturn(100L)
        `when`(world.economy).thenReturn(economy)
        val exchange = mock(ExchangeService::class.java)
        `when`(world.exchange).thenReturn(exchange)
    }

    @AfterEach
    fun restore() {
        `when`(world.economy).thenReturn(originalEconomy)
        `when`(world.exchange).thenReturn(null)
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

    @Test
    fun aClosedExchangeChangesNoChoiceOfTheCoordinatorOrTheBrain() {
        val choices = (1..SEEDS).map { seed -> "coordinator " + choice(seed) { MerchantingCoordinator.accept(it) } } +
            (1..SEEDS).map { seed ->
                "brain " + choice(seed) {
                    BotBrain().process(it)?.accept(it)
                }
            }

        assertEquals(EXPECTED, choices)
    }
}
