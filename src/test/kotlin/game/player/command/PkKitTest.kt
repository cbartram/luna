package game.player.command

import api.bot.script.InventoryProductionFixtures
import io.luna.LunaContext
import io.luna.game.model.def.EquipmentDefinition
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.PlayerCredentials
import io.luna.net.client.GameClient
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

/**
 * Checks what the player killing kits hold and how they are added.
 *
 * @author cbartram
 */
class PkKitTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun initialize() {
            InventoryProductionFixtures.initializeCombat()
        }
    }

    private fun player(): Player {
        val context = mock(LunaContext::class.java, RETURNS_DEEP_STUBS)
        `when`(context.game.thread).thenReturn(Thread.currentThread())
        return Player(context, PlayerCredentials("killer", "fixture")).also {
            it.setClient(mock(GameClient::class.java, RETURNS_DEEP_STUBS))
        }
    }

    private fun names(kit: PkKit) = kit.items.map { ItemDefinition.ALL.retrieve(it.id).name }

    @Test
    fun kitsHoldTheItemsTheyName() {
        assertEquals(listOf("Karils coif", "Karils leathertop", "Karils leatherskirt", "Amulet of fury",
            "Obsidian cape", "Magic shortbow", "Black d'hide vamb", "Ranger boots", "Archers ring", "Rune arrow",
            "Ranging potion(4)", "Ranging potion(4)") + List(4) { "Super restore(4)" }, names(PkKit.RANGED))
        assertEquals(listOf("Ahrims hood", "Ahrims robetop", "Ahrims robeskirt", "Amulet of fury", "Saradomin cape",
            "Master wand", "Mage's book", "Infinity gloves", "Infinity boots", "Seers ring", "Water rune",
            "Death rune", "Blood rune", "Magic potion(4)", "Magic potion(4)") + List(4) { "Super restore(4)" },
            names(PkKit.MAGIC))
        assertEquals("Shark", ItemDefinition.ALL.retrieve(PkKit.SHARK).name)
    }

    @Test
    fun everyPieceOfGearGoesInItsOwnSlot() {
        for (kit in PkKit.values()) {
            val slots = kit.items.mapNotNull { EquipmentDefinition.ALL.get(it.id).orElse(null)?.index }
            assertEquals(slots.distinct(), slots, "$kit")
        }
    }

    @Test
    fun sharksFillTheSlotsThatAreLeft() {
        for (kit in PkKit.values()) {
            val plr = player()
            assertTrue(kit.give(plr))
            assertTrue(plr.inventory.containsAll(kit.items))
            assertEquals(28 - kit.items.size, plr.inventory.computeAmountForId(PkKit.SHARK))
            assertEquals(0, plr.inventory.computeRemainingSize())
        }
    }

    @Test
    fun aKitThatDoesNotFitAddsNothing() {
        val plr = player()
        plr.inventory.add(Item(PkKit.SHARK, 28 - PkKit.MAGIC.items.size + 1))
        val before = plr.inventory.computeRemainingSize()

        assertFalse(PkKit.MAGIC.give(plr))

        assertEquals(before, plr.inventory.computeRemainingSize())
    }
}
