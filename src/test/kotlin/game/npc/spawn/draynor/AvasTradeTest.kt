package game.npc.spawn.draynor

import api.bot.script.InventoryProductionFixtures
import game.npc.spawn.draynor.AvasTrade.ARROWS
import game.npc.spawn.draynor.AvasTrade.COINS
import game.npc.spawn.draynor.AvasTrade.PRICE
import game.npc.spawn.draynor.AvasTrade.STEEL_ARROW
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.combat.AvasDevice
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`

/**
 * Checks what Ava takes for her capes, and that she takes nothing when a trade fails.
 *
 * @author cbartram
 */
class AvasTradeTest {

    private companion object {
        const val COAL = 453

        @BeforeAll
        @JvmStatic
        fun initialize() = InventoryProductionFixtures.initializeCombat()
    }

    private lateinit var player: Bot

    @BeforeEach
    fun setUp() {
        player = InventoryProductionFixtures.bot()
        ranged(50)
    }

    private fun ranged(level: Int) {
        `when`(player.skill(Skill.RANGED).staticLevel).thenReturn(level)
        `when`(player.skills.getSkill(Skill.RANGED).staticLevel).thenReturn(level)
    }

    private fun carry(vararg items: Item) = InventoryProductionFixtures.inventory(player, *items)

    private fun amount(id: Int) = player.inventory.computeAmountForId(id)

    private fun buy(device: AvasDevice) = AvasTrade.buy(player, device, AvasTrade.cost(player, device))

    @Test
    fun `an attractor costs coins`() {
        carry(Item(COINS, PRICE + 1))
        assertTrue(buy(AvasDevice.ATTRACTOR))
        assertEquals(1, amount(COINS))
        assertEquals(1, amount(AvasDevice.ATTRACTOR.id))
    }

    @Test
    fun `an accumulator costs arrows and coins`() {
        carry(Item(COINS, PRICE), Item(STEEL_ARROW, ARROWS))
        assertTrue(buy(AvasDevice.ACCUMULATOR))
        assertEquals(0, amount(COINS))
        assertEquals(0, amount(STEEL_ARROW))
        assertEquals(1, amount(AvasDevice.ACCUMULATOR.id))
    }

    @Test
    fun `an attractor is taken in place of the coins`() {
        carry(Item(COINS, PRICE), Item(STEEL_ARROW, ARROWS + 5), Item(AvasDevice.ATTRACTOR.id))
        assertTrue(buy(AvasDevice.ACCUMULATOR))
        assertEquals(PRICE, amount(COINS))
        assertEquals(5, amount(STEEL_ARROW))
        assertEquals(0, amount(AvasDevice.ATTRACTOR.id))
        assertEquals(1, amount(AvasDevice.ACCUMULATOR.id))
    }

    @Test
    fun `nothing is taken without the level or a part of the cost`() {
        carry(Item(COINS, PRICE), Item(STEEL_ARROW, ARROWS - 1))
        assertFalse(buy(AvasDevice.ACCUMULATOR))
        ranged(29)
        assertFalse(buy(AvasDevice.ATTRACTOR))
        assertEquals(PRICE, amount(COINS))
        assertEquals(ARROWS - 1, amount(STEEL_ARROW))
    }

    @Test
    fun `a full inventory needs a slot that the cost leaves empty`() {
        carry(Item(COINS, PRICE + 1))
        repeat(27) { carry(Item(COAL)) }
        assertFalse(buy(AvasDevice.ATTRACTOR))
        assertEquals(PRICE + 1, amount(COINS))

        player.inventory.remove(Item(COINS, 1))
        assertTrue(buy(AvasDevice.ATTRACTOR))
        assertEquals(0, amount(COINS))
        assertEquals(1, amount(AvasDevice.ATTRACTOR.id))
    }
}
