package api.bot.action.trading

import org.mockito.Mockito.spy
import kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn
import kotlin.coroutines.Continuation
import api.bot.script.BotScript
import com.google.gson.JsonObject
import kotlinx.coroutines.runBlocking
import org.mockito.Mockito.never
import org.mockito.Mockito.mockStatic
import org.mockito.Mockito.CALLS_REAL_METHODS
import kotlin.time.Duration.Companion.minutes
import java.util.concurrent.ThreadLocalRandom
import io.luna.game.model.EntityState
import engine.bot.coordinator.skill.NativeProductionOpportunities
import engine.bot.coordinator.MerchantWork
import api.predef.*
import api.bot.script.BotHerbFarmer
import engine.bot.coordinator.OrderOutings
import engine.bot.gear.BotGearSet
import game.bot.scripts.trading.NativeProductionSaleScript
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.verify
import engine.bot.coordinator.WorldSpawnActivities
import game.bot.scripts.CollectGroundItemBotScript
import game.bot.scripts.skills.PickpocketBotScript
import io.luna.game.model.Position
import io.luna.game.model.item.Item
import io.luna.game.model.mob.bot.Bot
import engine.exchange.OfferType
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`
import com.google.gson.JsonParser
import java.nio.file.Files
import java.nio.file.Path

/**
 * The limits of the outings for buy offers that pick up what lies on the ground or steal seeds.
 *
 * @author cbartram
 */
internal class ExchangeOrderOutingTest : ExchangeOrderFixture() {

    private companion object {
        const val ROBE_TOP = 542
        const val RANARR = 5295
        const val HARRALANDER = 5294
        const val SNAPDRAGON = 5300
        const val MIND_RUNE = 558
        const val LOBSTER = 379
    }

    private val baskets = ArrayList<BotExchangeBasket>()

    @AfterEach
    fun settleBaskets() {
        baskets.forEach { basket -> owners[basket]?.let { basket.sell(it, staying = false) } }
        baskets.clear()
        owners.clear()
    }

    private val owners = HashMap<BotExchangeBasket, Bot>()

    /** A bot at [at] that takes part, with [bank]. */
    private fun seeker(name: String = "alice", thieving: Int = 1, at: Position = Position(3100, 3480),
                       vararg bank: Item): Bot {
        val bot = bot(name, true, *bank)
        `when`(bot.position).thenReturn(at)
        `when`(bot.skill(SKILL_THIEVING).staticLevel).thenReturn(thieving)
        `when`(bot.skill(SKILL_THIEVING).level).thenReturn(thieving)
        `when`(bot.thieving.level).thenReturn(thieving)
        `when`(bot.thieving.staticLevel).thenReturn(thieving)
        return bot
    }

    private fun held(bot: Bot, script: Any?): BotExchangeBasket {
        val basket = checkNotNull(when (script) {
            is CollectGroundItemBotScript -> script.basket
            is PickpocketBotScript -> script.basket
            else -> null
        })
        baskets += basket
        owners[basket] = bot
        return basket
    }

    @Test
    fun oneRobeForLessThanTheLeastOrderIsNoWork() = exchange {
        offer(OfferType.BUY, ROBE_TOP, 1, 60)

        assertTrue(OrderOutings.pickups(seeker(), setOf(ROBE_TOP)).isEmpty())
    }

    @Test
    fun nobodyWalksAcrossTheWorldForALittle() = exchange {
        offer(OfferType.BUY, ROBE_TOP, 1, 110)

        assertEquals(1, OrderOutings.pickups(seeker(), setOf(ROBE_TOP)).size)
        assertTrue(OrderOutings.pickups(seeker("far", at = Position(2200, 3000)), setOf(ROBE_TOP)).isEmpty())
    }

    @Test
    fun oneSpawnFeedsOneBot() = exchange {
        val first = seeker("first")
        val second = seeker("second")
        offer(OfferType.BUY, ROBE_TOP, 40, 100)

        val basket = held(first, OrderOutings.pickups(first, setOf(ROBE_TOP)).single().start())

        assertTrue(basket.parts.single().quantity < 40, "Part of the order is left.")
        assertTrue(OrderOutings.pickups(second, setOf(ROBE_TOP)).isEmpty())

        basket.sell(first, staying = false)
        assertEquals(1, OrderOutings.pickups(second, setOf(ROBE_TOP)).size)
    }

    @Test
    fun aBotThatLeavesGivesItsShareUp() = exchange {
        val bot = seeker()
        offer(OfferType.BUY, ROBE_TOP, 3, 100)
        val basket = held(bot, OrderOutings.pickups(bot, setOf(ROBE_TOP)).single().start())
        assertEquals(3L, NativeOutputDemand.deskPromised(server.world, ROBE_TOP, System.currentTimeMillis()))

        basket.sell(bot, staying = false)

        assertEquals(0L, NativeOutputDemand.deskPromised(server.world, ROBE_TOP, System.currentTimeMillis()))
        assertNull(BotExchangeOrders.work(bot, ROBE_TOP))
    }

    /** What a script does before each pass of its work, and whether that ends the pass. */
    private fun beforeWork(script: BotScript): Any? {
        val method = script.javaClass.getDeclaredMethod("beforeZoneWork", Continuation::class.java)
            .apply { isAccessible = true }
        return runBlocking {
            suspendCoroutineUninterceptedOrReturn<Any?> { continuation -> method.invoke(script, continuation) }
        }
    }

    private fun promised(id: Int): Long =
        NativeOutputDemand.deskPromised(server.world, id, System.currentTimeMillis())

    /** What a restart leaves of the share of a bot: the record that is saved with it, but not the lease. */
    private fun restart(basket: BotExchangeBasket, item: Int) {
        basket.parts.forEach { NativeOutputDemand.release(it.identity) }
        assertEquals(0L, promised(item))
    }

    @Test
    fun theShareOfABotOutlivesASave() = exchange {
        val bot = seeker()
        offer(OfferType.BUY, ROBE_TOP, 3, 100)
        val script = OrderOutings.pickups(bot, setOf(ROBE_TOP)).single().start() as CollectGroundItemBotScript
        val basket = held(bot, script)
        val saved = script.snapshot().also { data ->
            val json = JsonObject()
            data.save(json)
            data.load(json)
        }
        restart(basket, ROBE_TOP)

        val restored = CollectGroundItemBotScript(bot, saved)
        assertEquals(basket.parts, checkNotNull(restored.basket).parts)
        beforeWork(restored)

        assertEquals(3L, promised(ROBE_TOP))
    }

    @Test
    fun theShareOfAThiefOutlivesASave() = exchange {
        val thief = seeker(thieving = 70, bank = arrayOf(Item(LOBSTER, 10)))
        offer(OfferType.BUY, RANARR, 50, 500)
        val script = checkNotNull(OrderOutings.pickpocket(thief, setOf(RANARR))).start() as PickpocketBotScript
        val basket = held(thief, script)
        val saved = script.snapshot().let { data ->
            val json = JsonObject()
            (data as PickpocketBotScript.Companion.PickpocketData).save(json)
            PickpocketBotScript.Companion.PickpocketData().also { it.load(json) }
        }
        restart(basket, RANARR)

        val restored = PickpocketBotScript(thief, saved)
        assertEquals(basket.parts, checkNotNull(restored.basket).parts)
        beforeWork(restored)

        assertEquals(1L, promised(RANARR))
    }

    @Test
    fun anOutingWhoseTimeIsOverStops() = exchange {
        val bot = seeker(thieving = 70, bank = arrayOf(Item(LOBSTER, 10)))
        offer(OfferType.BUY, ROBE_TOP, 3, 100)
        offer(OfferType.BUY, RANARR, 50, 500)
        val ground = OrderOutings.pickups(bot, setOf(ROBE_TOP)).single().start() as CollectGroundItemBotScript
        val thieving = checkNotNull(OrderOutings.pickpocket(bot, setOf(RANARR))).start() as PickpocketBotScript
        for ((script, basket) in listOf(ground to held(bot, ground), thieving to held(bot, thieving))) {
            val late = BotExchangeBasket(basket.parts, System.currentTimeMillis() - 1L)
            if (script is CollectGroundItemBotScript) script.basket = late else thieving.basket = late

            val spied = spy(script)

            assertEquals(true, beforeWork(spied))

            verify(spied).stop()
        }
    }

    @Test
    fun aThiefHoldsWhatASessionBringsOnAverage() = exchange {
        val thief = seeker(thieving = 70, bank = arrayOf(Item(LOBSTER, 10)))
        offer(OfferType.BUY, RANARR, 50, 500)
        offer(OfferType.BUY, HARRALANDER, 50, 100)
        val orders = setOf(RANARR, HARRALANDER)

        val basket = held(thief, checkNotNull(OrderOutings.pickpocket(thief, orders)).start())

        assertEquals(mapOf(RANARR to 1, HARRALANDER to 2), basket.parts.associate { it.itemId to it.quantity })
    }

    @Test
    fun theSewerRunesAreMeasuredToTheWayDown() = exchange {
        offer(OfferType.BUY, MIND_RUNE, 100, 60)

        val bot = seeker(at = Position(3238, 3458), bank = arrayOf(Item(MIND_RUNE, 1_000_000)))

        assertEquals(1, OrderOutings.pickups(bot, setOf(MIND_RUNE)).size)
    }

    @Test
    fun thievesGoForTheSeedsThatPayAndNeedTheLevelAndFood() = exchange {
        val thief = seeker(thieving = 70, bank = arrayOf(Item(LOBSTER, 10)))
        offer(OfferType.BUY, RANARR, 50, 500)
        offer(OfferType.BUY, HARRALANDER, 50, 100)
        val orders = setOf(RANARR, HARRALANDER)

        val choice = checkNotNull(OrderOutings.pickpocket(thief, orders))
        assertNull(OrderOutings.pickpocket(seeker("novice", thieving = 37, bank = arrayOf(Item(LOBSTER, 10))), orders))
        assertNull(OrderOutings.pickpocket(seeker("hungry", thieving = 70), orders))

        val basket = held(thief, choice.start())
        assertEquals(setOf(RANARR, HARRALANDER), basket.parts.map { it.itemId }.toSet())
        assertTrue(basket.parts.all { it.quantity in 1..10 }, "A share of each order: ${basket.parts}")
    }

    @Test
    fun aSeedThatIsSeldomFoundAndPaysLittleIsNoWork() = exchange {
        val thief = seeker(thieving = 70, bank = arrayOf(Item(LOBSTER, 10)))
        offer(OfferType.BUY, HARRALANDER, 50, 30)

        assertNull(OrderOutings.pickpocket(thief, setOf(HARRALANDER)))
    }

    @Test
    fun onlySoManyThievesGoForSeedsAtOnce() = exchange {
        offer(OfferType.BUY, RANARR, 500, 500)
        fun thief(name: String) = seeker(name, thieving = 70, bank = arrayOf(Item(LOBSTER, 10)))
        repeat(OrderOutings.MOST_THIEVES) {
            val bot = thief("thief$it")
            held(bot, checkNotNull(OrderOutings.pickpocket(bot, setOf(RANARR))).start())
        }

        assertNull(OrderOutings.pickpocket(thief("late"), setOf(RANARR)))
    }

    @Test
    fun aSeedThatASessionSeldomBringsIsNotHeld() = exchange {
        val thief = seeker(thieving = 70, bank = arrayOf(Item(LOBSTER, 10)))
        offer(OfferType.BUY, RANARR, 50, 500)
        offer(OfferType.BUY, SNAPDRAGON, 50, 500)

        val basket = held(thief, checkNotNull(OrderOutings.pickpocket(thief, setOf(RANARR, SNAPDRAGON))).start())

        assertEquals(listOf(RANARR), basket.parts.map { it.itemId })
    }

    @Test
    fun aFarmerKeepsTheSeedsThatItLacksAndSellsOnlyWhatItGotForTheOffers() = exchange {
        // The name makes it one of the herb farmers.
        val lacking = seeker("farmer2", thieving = 70, bank = arrayOf(Item(LOBSTER, 10)))
        `when`(lacking.farming.staticLevel).thenReturn(50)
        offer(OfferType.BUY, RANARR, 50, 500)
        assertTrue(BotHerbFarmer.isHerbFarmer(lacking))
        assertNull(OrderOutings.pickpocket(lacking, setOf(RANARR)))

        val stocked = seeker("farmer2", thieving = 70, bank = arrayOf(Item(LOBSTER, 10), Item(RANARR, 8)))
        `when`(stocked.farming.staticLevel).thenReturn(50)
        val basket = held(stocked, checkNotNull(OrderOutings.pickpocket(stocked, setOf(RANARR))).start())
        stocked.inventory.add(Item(RANARR, 2))

        assertEquals(2, BotTradeManager.saleableAmount(stocked, RANARR))
        basket.sell(stocked, staying = true)
        verify(stocked.scriptStack).softPushHead(any(NativeProductionSaleScript::class.java))
    }

    @Test
    fun aBotThatWantsAnItemForItselfDoesNotFetchItForOthers() = exchange {
        offer(OfferType.BUY, ROBE_TOP, 5, 100)
        val wearer = seeker("wearer")
        `when`(wearer.preferences.gear).thenReturn(setOf(BotGearSet.MONK_ROBES))
        assertTrue(OrderOutings.pickups(wearer, setOf(ROBE_TOP)).isEmpty())

        // With one of its own it fetches more for others.
        val dressed = seeker("wearer", bank = arrayOf(Item(ROBE_TOP)))
        `when`(dressed.preferences.gear).thenReturn(setOf(BotGearSet.MONK_ROBES))
        assertEquals(1, OrderOutings.pickups(dressed, setOf(ROBE_TOP)).size)
    }

    /** A closed exchange changes nothing for any of these kinds of work, and draws no random number. */
    private fun staysAsItWas(bot: Bot, item: Int) {
        `when`(bot.state).thenReturn(EntityState.ACTIVE)
        offer(OfferType.BUY, item, 3, 500)
        server.service.isEnabled = false
        mockStatic(ThreadLocalRandom::class.java, CALLS_REAL_METHODS).use { random ->
            assertNull(MerchantWork.orderScript(bot, System.currentTimeMillis()))
            assertNull(NativeProductionOpportunities.merchantScript(bot, 15.minutes, ordersOnly = true))
            assertTrue(OrderOutings.pickups(bot, setOf(item)).isEmpty())
            assertNull(OrderOutings.pickpocket(bot, setOf(item)))
            random.verify({ ThreadLocalRandom.current() }, never())
        }
    }

    @Test
    fun aClosedExchangeSendsNobodyToTheGround() = exchange {
        staysAsItWas(seeker(), ROBE_TOP)
    }

    @Test
    fun aClosedExchangeSendsNoThiefForSeeds() = exchange {
        staysAsItWas(seeker(thieving = 70, bank = arrayOf(Item(LOBSTER, 10))), RANARR)
    }

    @Test
    fun aClosedExchangeHasNothingEnchanted() = exchange {
        staysAsItWas(seeker(bank = arrayOf(Item(1694, 3), Item(564, 3), Item(555, 3))), 1727)
    }

    @Test
    fun betterThievesAreFasterAndEverySeedHasItsChance() {
        assertTrue(OrderOutings.ticksPerPocket(99) < OrderOutings.ticksPerPocket(38))
        val chances = OrderOutings.SEED_CHANCES
        assertTrue(chances.getValue(RANARR) < chances.getValue(HARRALANDER))
        assertTrue(chances.getValue(RANARR) in 0.001..0.01, "${chances[RANARR]}")
    }

    @Test
    fun theCampsHaveTheSpawnsThatTheyName() {
        val spawns = JsonParser.parseString(Files.readString(Path.of("data/game/world/item_spawns.json")))
            .asJsonArray.map { it.asJsonObject }
        for (camp in WorldSpawnActivities.camps) {
            for ((id, count) in camp.spawns) {
                val found = spawns.filter {
                    val at = it.getAsJsonObject("position")
                    it.get("id").asInt == id &&
                        Position(at.get("x").asInt, at.get("y").asInt, at.get("z")?.asInt ?: 0) in camp.zone.area
                }
                assertEquals(count, found.size, "$id at ${camp.zone}")
                assertNotNull(found.firstOrNull())
                assertEquals(camp.respawnTicks, found.first().get("respawn_ticks")?.asInt ?: 100, "${camp.zone}")
            }
        }
    }
}
