package game.item.consumable

import api.bot.script.InventoryProductionFixtures
import api.predef.scriptListeners
import api.predef.scriptMatchers
import game.player.item.consume.food.Food
import game.player.item.consume.food.Food.Companion.canEat
import game.player.item.consume.potion.Potion
import io.luna.game.action.Action
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.item.Item
import io.luna.game.model.mob.bot.Bot
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.Mockito.`when`
import org.mockito.Mockito.inOrder
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify

/**
 * Eats and drinks through the real food and potion scripts: which of them share a tick, and how long each blocks the
 * next one.
 *
 * @author cbartram
 */
class ComboEatingTest {

    companion object {
        private lateinit var eatScript: Any
        private lateinit var drinkScript: Any

        @JvmStatic @BeforeAll fun loadScripts() {
            InventoryProductionFixtures.initializeCombat()
            val ids = Food.SHARK.ids.toList() + Food.KARAMBWAN.ids.toList() + Potion.PRAYER_POTION.doses + 229
            for (id in ids) {
                if (ItemDefinition.ALL.get(id).isEmpty) {
                    val definition = mock(ItemDefinition::class.java)
                    `when`(definition.id()).thenReturn(id)
                    `when`(definition.name).thenReturn("Item $id")
                    ItemDefinition.ALL.storeDefinition(definition)
                }
            }
            eatScript = load("game.item.consumable.food.EatFood")
            drinkScript = load("game.item.consumable.potion.DrinkPotion")
        }

        /** Creates a script instance and removes what it registered, so it answers no events of other tests. */
        private fun load(name: String): Any {
            val listeners = scriptListeners.size
            val matchers = scriptMatchers.size
            val script = Class.forName(name).getConstructor(Array<String>::class.java)
                .newInstance(emptyArray<String>() as Any)
            scriptListeners.subList(listeners, scriptListeners.size).clear()
            scriptMatchers.subList(matchers, scriptMatchers.size).clear()
            return script
        }
    }

    private lateinit var bot: Bot
    private var tick = 100L

    @BeforeEach fun player() {
        bot = InventoryProductionFixtures.bot()
        val world = bot.world
        `when`(world.currentTick).thenAnswer { tick }
        // The fixture bot is a mock, so actions are handed to its real queue here.
        org.mockito.Mockito.doAnswer { bot.actions.submit(it.getArgument(0)); null }.`when`(bot)
            .submitAction(org.mockito.ArgumentMatchers.any(Action::class.java))
    }

    @AfterEach fun resetTheTick() {
        val world = bot.world
        `when`(world.currentTick).thenReturn(0)
    }

    private fun give(vararg ids: Int) = ids.forEach { bot.inventory.add(Item(it)) }

    private fun eat(slot: Int): Boolean {
        val item = bot.inventory[slot]!!
        val food = Food.ID_TO_FOOD.getValue(item.id)
        eatScript.javaClass.methods.single { it.name == "eat" && it.parameterCount == 5 }
            .invoke(eatScript, bot, item, food, slot, food.getNextId(item.id) ?: food.leftover)
        return bot.inventory[slot] == null
    }

    private fun drink(slot: Int): Boolean {
        val item = bot.inventory[slot]!!
        drinkScript.javaClass.methods.single { it.name == "drink" }
            .invoke(drinkScript, bot, item, Potion.DOSE_TO_POTION.getValue(item.id), slot)
        return bot.inventory[slot]!!.id != item.id
    }

    private val shark = Food.SHARK.ids.first()
    private val karambwan = Food.KARAMBWAN.ids.first()
    private val prayerPotion = Potion.PRAYER_POTION.threeDose

    @Test fun aKarambwanFollowsFoodOnTheSameTickAndBothAttackDelaysCount() {
        give(shark, karambwan)
        assertTrue(eat(0))
        assertTrue(bot.canEat(Food.KARAMBWAN))
        assertTrue(eat(1))
        val combat = bot.combat
        val order = inOrder(combat)
        order.verify(combat).addFoodDelay(3)
        order.verify(combat).addFoodDelay(2)
    }

    @Test fun aPotionFitsBetweenFoodAndAKarambwan() {
        give(shark, prayerPotion, karambwan)
        assertTrue(eat(0))
        assertTrue(drink(1))
        assertTrue(eat(2))
    }

    @Test fun aKarambwanEatenFirstBlocksFoodPotionsAndAnotherKarambwanForTwoTicks() {
        give(karambwan, shark, prayerPotion, karambwan)
        assertTrue(eat(0))
        for (later in 0..1) {
            tick = 100L + later
            assertFalse(bot.canEat(Food.SHARK))
            assertFalse(bot.canEat(Food.KARAMBWAN))
            assertFalse(eat(1))
            assertFalse(drink(2))
            assertFalse(eat(3))
        }
        tick = 102
        assertTrue(bot.canEat(Food.SHARK))
        assertTrue(eat(1))
        assertTrue(drink(2))
        assertTrue(eat(3))
    }

    @Test fun twoOrdinaryFoodsShareOneTimer() {
        give(shark, shark)
        assertTrue(eat(0))
        tick = 102
        assertFalse(bot.canEat(Food.SHARK))
        assertFalse(eat(1))
        tick = 103
        assertTrue(bot.canEat(Food.SHARK))
        assertTrue(eat(1))
    }

    @Test fun aKarambwanLeavesTheTimerOfTheFoodBeforeItAlone() {
        give(shark, karambwan, shark)
        assertTrue(eat(0))
        assertTrue(eat(1))
        tick = 103
        assertTrue(eat(2))
    }

    @Test fun askingWhetherFoodCanBeEatenStartsNoTimer() {
        give(shark)
        assertTrue(bot.canEat(Food.SHARK))
        assertTrue(bot.canEat(Food.KARAMBWAN))
        assertTrue(eat(0))
        val combat = bot.combat
        verify(combat, never()).addFoodDelay(2)
        verify(combat).addFoodDelay(anyInt())
    }
}
