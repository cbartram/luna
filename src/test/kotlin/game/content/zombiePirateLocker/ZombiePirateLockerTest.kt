package game.content.zombiePirateLocker

import api.bot.script.InventoryProductionFixtures
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

/**
 * Tests the loot of the lockers on the pirate ship.
 *
 * @author cbartram
 */
class ZombiePirateLockerTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun definitions() = InventoryProductionFixtures.initialize()
    }

    @Test
    fun `every key gives something`() {
        assertEquals(1.0, ZombiePirateLocker.LOOT.sumOf { it.chance }, 1e-9)
        assertEquals(24, ZombiePirateLocker.LOOT.count())
    }

    @Test
    fun `a key gives exactly one stack or pair of its table`() {
        repeat(500) { assertEquals(1, ZombiePirateLocker.LOOT.roll(null, null).size) }
    }

    @Test
    fun `stacks of food, potions and ore come as notes`() {
        // The food, the potion and the ore themselves, whose notes have the next number.
        val items = setOf(8036, 8038, 8040, 8042, 444)
        val loot = ZombiePirateLocker.LOOT.map { it.id }
        assertEquals(emptyList<Int>(), loot.filter { it in items })
        assertEquals(items.map { it + 1 }.toSet(), loot.filter { it - 1 in items }.toSet())
    }

    @Test
    fun `the scroll is a roll of its own`() {
        val scroll = ZombiePirateLocker.SCROLL.single()
        assertEquals(8053, scroll.id)
        assertEquals(1.0 / 275, scroll.chance, 1e-9)
    }
}
