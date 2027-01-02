package api.bot.action

import api.bot.script.InventoryProductionFixtures
import game.player.item.consume.potion.Potion
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

/**
 * Checks which potions a trip packs on top of its kit.
 *
 * @author cbartram
 */
class BotPotionTripNeedsTest {

    private companion object {

        @JvmStatic
        @BeforeAll
        fun fixtures() = InventoryProductionFixtures.initialize()
    }

    private fun need(vararg choices: Potion, requires: Set<Potion> = emptySet()) =
        BotPotionTrip.Need(choices.toList(), 1, 0, requires)

    private val antipoison = need(Potion.SUPER_ANTIPOISON)
    private val needs = listOf(antipoison, need(Potion.PRAYER_POTION, Potion.SUPER_RESTORE), need(Potion.SUPER_RESTORE),
        need(Potion.SARADOMIN_BREW, requires = setOf(Potion.SUPER_RESTORE)))

    @Test
    fun `a trip to a lair leaves the prayer potions of the kit alone`() {
        assertEquals(listOf(antipoison), BotPotionSupport.tripNeeds(needs, recoversAlone = true))
    }

    @Test
    fun `another trip packs what it did before`() {
        assertSame(needs, BotPotionSupport.tripNeeds(needs, recoversAlone = false))
    }
}
