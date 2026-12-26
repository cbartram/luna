package api.bot.action.eating

import api.bot.BotCoroutineContext
import api.bot.action.BotActionHandler
import api.bot.action.BotInventoryActionHandler
import api.bot.script.InventoryProductionFixtures
import game.player.item.consume.food.Food
import game.player.item.consume.food.Food.Companion.lastEat
import game.player.item.consume.food.Food.Companion.lastKarambwan
import io.luna.game.model.item.Item
import io.luna.game.model.mob.bot.Bot
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.Mockito.*

/**
 * Bots eating a karambwan in the same tick as their food.
 *
 * @author cbartram
 */
class ComboEatingBotTest {
    companion object {
        @JvmStatic
        @BeforeAll
        fun initialize() = InventoryProductionFixtures.initialize()
    }

    private fun bot(health: Int = 30, dextrous: Boolean = true, karambwan: Boolean = true): Bot {
        val bot = InventoryProductionFixtures.bot()
        `when`(bot.health).thenReturn(health)
        `when`(bot.totalHealth).thenReturn(99)
        `when`(bot.personality.isDextrous).thenReturn(dextrous)
        `when`(bot.navigator.currentPending).thenReturn(null)
        InventoryProductionFixtures.inventory(bot, Item(Food.SHARK.id))
        if (karambwan) InventoryProductionFixtures.inventory(bot, Item(Food.KARAMBWAN.id))
        val inventory = bot.actionHandler.inventory
        `when`(inventory.clickItem(anyInt(), anyInt(), anyInt())).thenAnswer {
            bot.inventory.set(it.getArgument(2), null)
            true
        }
        return bot
    }

    /** The items the bot clicked, in order. */
    private fun clicks(bot: Bot): List<Int> = mockingDetails(bot.actionHandler.inventory).invocations
        .filter { it.method.name == "clickItem" }.map { it.getArgument<Int>(1) }

    private fun eat(bot: Bot): Unit = runBlocking(BotCoroutineContext(bot)) {
        ComboEating.eat(bot, CarriedFood(0, Food.SHARK.id, Food.SHARK), bot.health)
        Unit
    }

    @Test
    fun aSkilledBotEatsItsFoodThenAKarambwan() {
        val bot = bot()
        eat(bot)
        assertEquals(listOf(Food.SHARK.id, Food.KARAMBWAN.id), clicks(bot))
    }

    @Test
    fun anUnskilledBotEatsAsBefore() {
        val bot = bot(dextrous = false)
        eat(bot)
        assertEquals(emptyList<Int>(), clicks(bot))
    }

    @Test
    fun aKarambwanIsNotWastedOnABotThatIsNotLow() {
        for (health in listOf(46, 70)) {
            val bot = bot(health = health)
            eat(bot)
            assertEquals(emptyList<Int>(), clicks(bot))
        }
    }

    @Test
    fun noKarambwanNoCombo() {
        val bot = bot(karambwan = false)
        eat(bot)
        assertEquals(emptyList<Int>(), clicks(bot))
    }

    @Test
    fun aSkilledBotSavesItsKarambwansForACombo() {
        val bot = bot()
        val foods = listOf(CarriedFood(0, Food.KARAMBWAN.id, Food.KARAMBWAN), CarriedFood(1, Food.SHARK.id, Food.SHARK))
        assertEquals(listOf(Food.SHARK), ComboEating.choices(bot, foods).map { it.food })
        assertEquals(foods.take(1), ComboEating.choices(bot, foods.take(1)))
        assertEquals(foods, ComboEating.choices(bot(dextrous = false), foods))
    }

    @Test
    fun onlyASkilledBotPacksKarambwansFromItsBank(): Unit = runBlocking<Unit> {
        for (dextrous in listOf(true, false)) {
            val bot = bot(dextrous = dextrous, karambwan = false)
            InventoryProductionFixtures.bank(bot, Item(Food.KARAMBWAN.id, 20))
            ComboEating.pack(bot)
            val withdrawals = mockingDetails(bot.actionHandler.banking).invocations
                .filter { it.method.name == "withdraw" }.map { it.getArgument<Item>(0).amount }
            assertEquals(if (dextrous) listOf(ComboEating.PACKED) else emptyList(), withdrawals)
        }
    }

    @Test
    fun aSkilledBotReachesPastItsKarambwanForOtherFood(): Unit = runBlocking<Unit> {
        val bot = bot(karambwan = false)
        bot.inventory.set(0, Item(Food.KARAMBWAN.id))
        bot.inventory.set(1, Item(Food.SHARK.id))
        `when`(bot.output.sendInventoryItemClick(anyInt(), anyInt(), anyInt())).thenAnswer {
            bot.inventory.set(it.getArgument(1), null)
            true
        }
        BotInventoryActionHandler(bot, mock(BotActionHandler::class.java)).eatAnyFood()
        assertNull(bot.inventory[1])
        assertEquals(Food.KARAMBWAN.id, bot.inventory[0]?.id)
    }

    @Test
    fun theEatingTimersAreRespected() {
        val ate = bot()
        ate.lastEat.reset().start()
        eat(ate)
        assertEquals(emptyList<Int>(), clicks(ate))

        val blocked = bot()
        blocked.lastKarambwan.reset().start()
        eat(blocked)
        assertEquals(emptyList<Int>(), clicks(blocked))
    }
}
