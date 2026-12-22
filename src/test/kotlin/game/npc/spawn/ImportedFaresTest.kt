package game.npc.spawn

import api.bot.script.InventoryProductionFixtures
import game.npc.spawn.ferries.Ferryman
import game.npc.spawn.shantayPass.ShantayPass
import game.npc.spawn.unkah.UnkahGuards
import game.obj.crossings.CrossingRule
import io.luna.game.model.item.Item
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.never
import org.mockito.Mockito.verify

/**
 * Checks that the ferrymen and the guards of the imported areas ask for their whole price.
 *
 * @author cbartram
 */
class ImportedFaresTest {

    companion object {
        private const val COINS = 995

        @JvmStatic
        @BeforeAll
        fun load() = InventoryProductionFixtures.initialize()
    }

    @Test
    fun ferryTakesTheWholeFareOrNothing() {
        val ferry = Ferryman.ANDRAS_AT_PORT_PHASMATYS
        val player = InventoryProductionFixtures.bot()
        player.inventory.add(Item(COINS, ferry.fare - 1))
        ferry.sail(player)
        assertEquals(ferry.fare - 1, player.inventory.computeAmountForId(COINS))
        verify(player, never()).submitAction(any())

        player.inventory.add(Item(COINS, 2))
        ferry.sail(player)
        assertEquals(1, player.inventory.computeAmountForId(COINS))
        verify(player).submitAction(any())
    }

    @Test
    fun guardSellsAPassForTheWholePriceOnly() {
        val player = InventoryProductionFixtures.bot()
        player.inventory.add(Item(COINS, CrossingRule.PASS_PRICE - 1))
        UnkahGuards.sellPass(player)
        assertFalse(player.inventory.contains(ShantayPass.PASS))
        assertEquals(CrossingRule.PASS_PRICE - 1, player.inventory.computeAmountForId(COINS))

        player.inventory.add(Item(COINS, 2))
        UnkahGuards.sellPass(player)
        assertTrue(player.inventory.contains(ShantayPass.PASS))
        assertEquals(1, player.inventory.computeAmountForId(COINS))
    }
}
