package game.content.wildernessLairs

import api.bot.script.InventoryProductionFixtures
import engine.controllers.WildernessLocatableController
import game.content.wildernessLairs.LairFee.lairFeePaid
import game.content.wildernessLairs.WildernessLairs.lairDiedAt
import io.luna.game.model.Position
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.PlayerRights
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.`when`
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify

/**
 * Checks who gets through the doors of the Wilderness lairs, and where a death or a logout inside leaves a player.
 *
 * @author cbartram
 */
class WildernessLairsTest {

    companion object {
        private const val COINS = 995

        @JvmStatic
        @BeforeAll
        fun load() = InventoryProductionFixtures.initialize()
    }

    private val way = WildernessLairs.ENTRANCES.first { it.lair == WildernessLair.VETION }

    @BeforeEach
    fun open() {
        WildernessLair.allOpen = true
    }

    @AfterEach
    fun close() {
        WildernessLair.allOpen = false
    }

    private fun bot(coins: Int) = InventoryProductionFixtures.bot().also {
        `when`(it.isBot).thenReturn(true)
        InventoryProductionFixtures.inventory(it, Item(COINS, coins))
    }

    @Test
    fun `a lair without its boss stays shut to players`() {
        WildernessLair.allOpen = false
        for (closed in WildernessLairs.ENTRANCES.filter { it.lair?.isOpen != true }) {
            val plr = mock(Player::class.java)
            `when`(plr.rights).thenReturn(PlayerRights.PLAYER)

            WildernessLairs.enter(plr, closed)

            verify(plr).sendMessage(WildernessLairs.CLOSED)
            verify(plr, never()).move(any())
        }
    }

    @Test
    fun `staff walk into a closed lair`() {
        WildernessLair.allOpen = false
        val beast = WildernessLairs.ENTRANCES.single { it.lair == null }
        val plr = mock(Player::class.java)
        `when`(plr.rights).thenReturn(PlayerRights.MODERATOR)

        WildernessLairs.enter(plr, beast)

        verify(plr).move(beast.to)
    }

    @Test
    fun `one fee opens every lair`() {
        val bot = bot(LairFee.FEE)
        val doors = WildernessLairs.ENTRANCES.filter { it.lair != null }

        doors.forEach { WildernessLairs.enter(bot, it) }

        doors.forEach { verify(bot).move(it.to) }
        assertEquals(0, bot.inventory.computeAmountForId(COINS))
    }

    @Test
    fun `nobody gets in without the fee`() {
        val bot = bot(LairFee.FEE - 1)

        WildernessLairs.enter(bot, way)

        verify(bot, never()).move(any())
        assertEquals(LairFee.FEE - 1, bot.inventory.computeAmountForId(COINS))
        assertFalse(bot.lairFeePaid)
    }

    @Test
    fun `the cave of Scorpia is free`() {
        val bot = bot(0)
        val cave = WildernessLairs.ENTRANCES.first { it.lair == WildernessLair.SCORPIA }

        WildernessLairs.enter(bot, cave)

        verify(bot).move(cave.to)
        assertFalse(bot.lairFeePaid)
    }

    @Test
    fun `the door names the level, the crowd and the teleports`() {
        fun warning(lair: WildernessLair) =
            WildernessLairs.warning(WildernessLairs.ENTRANCES.first { it.lair == lair }).flatten().joinToString(" ")

        val large = warning(WildernessLair.VETION)
        assertTrue("level 35 " in large && "several at a time" in large && "No teleport works" in large, large)
        val small = warning(WildernessLair.SPINDEL)
        assertTrue("level 29 " in small && "one at a time" in small && "best teleport jewellery" in small, small)
    }

    @Test
    fun `every lair is in the Wilderness`() {
        for (way in WildernessLairs.ENTRANCES) {
            val lair = way.lair ?: continue
            assertTrue(WildernessLocatableController.levelAt(way.to) > 20, "$lair")
            assertEquals(lair, WildernessLair.at(way.to))
        }
    }

    @Test
    fun `who logs out in a lair comes back in front of its door`() {
        for (lair in WildernessLair.BOSS_LAIRS) {
            val inside = WildernessLairs.ENTRANCES.first { it.lair == lair }.to
            assertEquals(lair.outside, WildernessLairs.exitFor(inside))
            assertTrue(WildernessLocatableController.levelAt(lair.outside) > 0, "$lair")
        }
        val caves = WildernessLairs.ESCAPE_POINTS.first()
        assertEquals(caves, WildernessLairs.exitFor(caves))
        assertEquals(Position(3200, 3200), WildernessLairs.exitFor(Position(3200, 3200)))
    }

    @Test
    fun `only a death in a lair is noted as one`() {
        val bot = bot(0)
        `when`(bot.position).thenReturn(Position(3200, 3700))
        WildernessLairs.died(bot, null)
        assertEquals(0L, bot.lairDiedAt)

        `when`(bot.position).thenReturn(way.to)
        WildernessLairs.died(bot, null)
        assertTrue(bot.lairDiedAt > 0)
    }

    @Test
    fun `every entrance has its own object tile`() {
        val ways = WildernessLairs.ENTRANCES + WildernessLairs.EXITS
        assertEquals(ways.size, ways.map { it.obj }.toSet().size)
    }
}
