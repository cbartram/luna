package game.content.charterShips

import api.bot.script.InventoryProductionFixtures
import game.content.sailing.Sailing
import io.luna.game.action.Action
import io.luna.game.model.Position
import io.luna.game.model.item.Item
import io.luna.game.model.mob.bot.Bot
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.never
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`

/**
 * Checks the fares and the list of ports of the charter ships, and who may board.
 *
 * @author cbartram
 */
class CharterShipsTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun initialize() = InventoryProductionFixtures.initialize()
    }

    /**
     * Lets a passenger with [items] ask for a trip from [from] to [to] and checks what it paid. Nobody sails for nothing.
     */
    private fun assertPays(paid: Int, items: List<Item>, from: CharterPort, to: CharterPort, change: (Bot) -> Unit = {}) {
        val passenger = InventoryProductionFixtures.bot()
        `when`(passenger.position).thenReturn(from.dock)
        `when`(passenger.isAlive).thenReturn(true)
        InventoryProductionFixtures.inventory(passenger, *items.toTypedArray())
        change(passenger)
        val before = passenger.inventory.computeAmountForId(Sailing.COINS)
        CharterShips.sail(passenger, 0, from, to)
        assertEquals(before - paid, passenger.inventory.computeAmountForId(Sailing.COINS))
        verify(passenger, if (paid > 0) times(1) else never()).submitAction(any<Action<*>>())
    }

    @Test
    fun passengersPayTheFareOnceOrStayAshore() {
        val (sarim, prifddinas) = CharterPort.PORT_SARIM to CharterPort.PRIFDDINAS
        val fare = sarim.fareTo(prifddinas)
        assertPays(fare, listOf(Item(Sailing.COINS, fare)), sarim, prifddinas)
        assertPays(0, listOf(Item(Sailing.COINS, fare - 1)), sarim, prifddinas)
        assertPays(0, emptyList(), sarim, prifddinas)
        assertPays(0, listOf(Item(Sailing.COINS, 1_000)), sarim, prifddinas) { `when`(it.isLocked).thenReturn(true) }
        assertPays(0, listOf(Item(Sailing.COINS, 1_000)), sarim, prifddinas) {
            `when`(it.position).thenReturn(Position(3222, 3218))
        }
    }

    @Test
    fun rumStaysOnKaramja() {
        val cargo = listOf(Item(Sailing.COINS, 1_000), Item(Sailing.KARAMJAN_RUM))
        for (port in listOf(CharterPort.MUSA_POINT, CharterPort.BRIMHAVEN)) assertPays(0, cargo, port, CharterPort.CATHERBY)
        assertPays(CharterPort.CATHERBY.fareTo(CharterPort.BRIMHAVEN), cargo, CharterPort.CATHERBY, CharterPort.BRIMHAVEN)
    }

    @Test
    fun faresAreCheapAndTheSameBothWays() {
        for (from in CharterPort.entries) {
            for (to in CharterPort.entries - from) {
                val fare = from.fareTo(to)
                assertTrue(fare in 30..250 && fare % 5 == 0, "$from to $to costs $fare")
                assertEquals(fare, to.fareTo(from), "$from to $to")
            }
        }
        assertTrue(CharterPort.PORT_SARIM.fareTo(CharterPort.MUSA_POINT) < CharterPort.PORT_SARIM.fareTo(CharterPort.PRIFDDINAS))
    }

    @Test
    fun everyPortSailsToAllTheOthers() {
        for (from in CharterPort.entries) {
            val pages = CharterShips.pages(from)
            assertTrue(pages.all { it.size in 1..4 }, "$from")
            assertEquals(CharterPort.entries - from, pages.flatten())
            val options = pages.flatten().map { CharterShips.option(from, it) }
            assertEquals(options.size, options.toSet().size)
        }
    }

    @Test
    fun portsAreFoundByTheirDocksOnly() {
        for (port in CharterPort.entries) assertEquals(port, CharterPort.near(port.dock))
        assertNull(CharterPort.near(Position(3222, 3218)))
        assertNull(CharterPort.near(CharterPort.PORT_SARIM.dock.translate(0, 0, 1)))
    }
}
