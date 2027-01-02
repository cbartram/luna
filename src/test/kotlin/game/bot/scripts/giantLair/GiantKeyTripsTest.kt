package game.bot.scripts.giantLair

import api.bot.boss.BossTarget
import api.bot.script.InventoryProductionFixtures
import api.bot.zone.SubZone
import game.content.bryophyta.BryophytaLair
import game.content.obor.OborLair
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`

/**
 * Tests which keys bots collect, and that every boss behind a gate has its tactics.
 *
 * @author cbartram
 */
class GiantKeyTripsTest {

    private companion object {

        @JvmStatic
        @BeforeAll
        fun fixtures() = InventoryProductionFixtures.initializeCombat()
    }

    @Test
    fun `bots that fight keep mossy keys`() {
        val bot = InventoryProductionFixtures.bot()
        `when`(bot.preferences.isSkiller).thenReturn(false)
        assertTrue(GiantKeyTrips.wantsKey(bot, BryophytaLair.MOSSY_KEY))
        assertFalse(GiantKeyTrips.wantsKey(bot, 995))
        `when`(bot.preferences.isSkiller).thenReturn(true)
        assertFalse(GiantKeyTrips.wantsKey(bot, BryophytaLair.MOSSY_KEY))
    }

    @Test
    fun `bots that fight keep giant keys`() {
        val bot = InventoryProductionFixtures.bot()
        `when`(bot.preferences.isSkiller).thenReturn(false)
        assertTrue(GiantKeyTrips.wantsKey(bot, OborLair.GIANT_KEY))
        assertFalse(GiantKeyTrips.wantsKey(bot, 995))
        `when`(bot.preferences.isSkiller).thenReturn(true)
        assertFalse(GiantKeyTrips.wantsKey(bot, OborLair.GIANT_KEY))
    }

    @Test
    fun `every boss in a private lair has its tactics, and no other boss`() {
        for (target in BossTarget.entries) {
            assertEquals(target.inPrivateLair, GiantKeyTrips.tacticsFor(target) != null, "$target")
        }
    }

    @Test
    fun `the giants of the Wilderness draw most bots that dare to go there`() {
        val best = BryophytaTactics.camps.maxBy { it.keyRate }
        assertEquals(SubZone.WILDERNESS_MOSS_GIANTS, best.zone)
    }

    @Test
    fun `hill giants in the Wilderness promise more keys than all others`() {
        val rates = OborTactics.camps.associate { it.zone to it.keyRate }
        assertEquals(OborLair.KEY_RATE, rates[SubZone.EDGEVILLE_DUNGEON_HILL_GIANTS])
        assertEquals(setOf(SubZone.EAST_WILDERNESS_HILL_GIANTS, SubZone.LAVA_MAZE_HILL_GIANTS,
                           SubZone.DEEP_WILDERNESS_DUNGEON_HILL_GIANTS),
                     rates.filterValues { it == OborLair.WILDERNESS_KEY_RATE }.keys)
    }
}
