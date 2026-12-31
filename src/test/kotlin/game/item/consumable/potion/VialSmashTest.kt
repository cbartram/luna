package game.item.consumable.potion

import api.bot.script.InventoryProductionFixtures
import api.event.Matcher
import api.predef.scriptMatchers
import com.google.common.collect.Multimap
import engine.ButtonScripts
import engine.ButtonScripts.click
import io.luna.game.action.Action
import io.luna.game.event.EventMatcherListener
import io.luna.game.event.impl.ItemClickEvent.ItemFirstClickEvent
import io.luna.game.model.item.Item
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.varp.PersistentVarp
import io.luna.game.model.mob.varp.PersistentVarpManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`

/**
 * Checks what drinking a potion leaves in the inventory with "Vial smash" on and off, and the buttons that set it.
 *
 * @author cbartram
 */
class VialSmashTest {

    companion object {

        private const val EMPTY_VIAL = 229
        private const val TWO_DOSES = 123
        private const val ONE_DOSE = 125
        private const val LOBSTER = 379

        private lateinit var drink: Map<Int, EventMatcherListener<ItemFirstClickEvent>>

        /**
         * Loads `drinkPotion.kts`, keeps its handlers for attack potions and takes everything it registered away again.
         */
        @JvmStatic
        @BeforeAll
        @Suppress("UNCHECKED_CAST")
        fun loadScript() {
            InventoryProductionFixtures.initialize()
            val actions = Matcher::class.java.getDeclaredField("actions").apply { isAccessible = true }
                .get(Matcher.get<ItemFirstClickEvent, Int>())
                as Multimap<Int, EventMatcherListener<ItemFirstClickEvent>>
            val firstMatcher = scriptMatchers.size
            try {
                Class.forName("game.item.consumable.potion.DrinkPotion").getConstructor(Array<String>::class.java)
                    .newInstance(emptyArray<String>() as Any)
                val added = scriptMatchers.drop(firstMatcher).toSet()
                drink = listOf(TWO_DOSES, ONE_DOSE).associateWith { id -> actions[id].single { it in added } }
            } finally {
                actions.values().removeAll(scriptMatchers.drop(firstMatcher).toSet())
                scriptMatchers.subList(firstMatcher, scriptMatchers.size).clear()
            }
        }
    }

    private lateinit var plr: Bot

    @BeforeEach
    fun player() {
        plr = InventoryProductionFixtures.bot()
        val varps = PersistentVarpManager(plr)
        `when`(plr.varpManager).thenReturn(varps)
    }

    /**
     * Drinks [potion] from the second slot, between two lobsters.
     */
    private fun drink(potion: Int) {
        InventoryProductionFixtures.inventory(plr, Item(LOBSTER), Item(potion), Item(LOBSTER))
        drink.getValue(potion).apply(ItemFirstClickEvent(plr, potion, 1, 3214))
        val submitted = ArgumentCaptor.forClass(Action::class.java)
        verify(plr).submitAction(submitted.capture())
        submitted.value.run()
    }

    private fun slots() = (0..2).map { plr.inventory.get(it)?.id }

    @Test
    fun theLastDoseLeavesAVialByDefault() {
        drink(ONE_DOSE)
        assertEquals(listOf(LOBSTER, EMPTY_VIAL, LOBSTER), slots())
    }

    @Test
    fun theLastDoseLeavesNothingWithVialSmash() {
        plr.varpManager.setValue(PersistentVarp.VIAL_SMASH, 1)
        drink(ONE_DOSE)
        assertEquals(listOf(LOBSTER, null, LOBSTER), slots())
        assertEquals(0, plr.inventory.computeAmountForId(EMPTY_VIAL))
        verify(plr).sendMessage("You have finished your potion.")
    }

    @Test
    fun vialSmashKeepsAPotionThatHasDosesLeft() {
        plr.varpManager.setValue(PersistentVarp.VIAL_SMASH, 1)
        drink(TWO_DOSES)
        assertEquals(listOf(LOBSTER, ONE_DOSE, LOBSTER), slots())
    }

    @Test
    fun theButtonsSetTheSavedChoice() {
        val buttons = ButtonScripts.load("game.item.consumable.potion.ToggleVialSmash",
            VialSmash.ON_BUTTON, VialSmash.OFF_BUTTON)
        buttons.click(plr, VialSmash.ON_BUTTON)
        verify(plr).sendVarp(PersistentVarp.VIAL_SMASH, true)
        buttons.click(plr, VialSmash.OFF_BUTTON)
        verify(plr).sendVarp(PersistentVarp.VIAL_SMASH, false)
    }

    @Test
    fun theChoiceIsReadFromTheSavedVarp() {
        assertEquals(EMPTY_VIAL, VialSmash.leftover(plr)?.id)
        plr.varpManager.setValue(PersistentVarp.VIAL_SMASH, 1)
        assertNull(VialSmash.leftover(plr))
    }
}
