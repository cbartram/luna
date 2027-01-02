package game.content.privateLair

import io.luna.game.model.Position
import io.luna.game.model.map.DynamicMapSpacePool
import io.luna.game.model.mob.Player
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Opens, shares and leaves private lairs with real map copies on a small map without objects.
 *
 * @author cbartram
 */
class PrivateLairTest {

    private val lairs = LairWorld()
    private val pool get() = lairs.pool
    private fun player() = lairs.player()
    private fun tick() = lairs.tick()

    private val respawn = Position(3222, 3222)

    private inner class Lair(override val capacity: Int = 1,
                             override val northEast: Position = Position(3103, 9823)) : PrivateLair() {
        val events = ArrayList<String>()
        override val southWest = Position(3080, 9800)
        override val arrival = Position(3091, 9815)
        override val outside = Position(3095, 9832)
        override fun opened(copy: LairCopy) { events += "opened ${copy.players.size}" }
        override fun entered(copy: LairCopy, player: Player) { events += "entered ${copy.players.size}" }
        override fun left(copy: LairCopy, player: Player) { events += "left ${copy.players.size}" }
        override fun closed(copy: LairCopy) { events += "closed" }
    }

    @Test
    fun `a player arrives in a copy, and leaves it by the door`() {
        val lair = Lair()
        val player = player()
        val copy = lair.open(player)
        assertSame(copy, LairCopy.of(player))
        assertEquals(lair.arrival, copy.real(player.position))
        assertEquals(copy.inside(lair.arrival), player.position)
        assertTrue(player.position.x >= DynamicMapSpacePool.MIN_X)
        copy.leave(player)
        assertEquals(lair.outside, player.position)
        assertNull(LairCopy.of(player))
        assertNull(player.dynamicMap)
        assertEquals(listOf("opened 0", "entered 1", "left 0", "closed"), lair.events)
        assertEquals(1, pool.instances.size)
        tick()
        assertTrue(pool.instances.isEmpty())
    }

    @Test
    fun `somebody who teleports or respawns stays where they went`() {
        val lair = Lair()
        val player = player()
        val copy = lair.open(player)
        player.move(respawn)
        assertEquals(respawn, player.position)
        assertNull(LairCopy.of(player))
        assertTrue(copy.isClosed)
        tick()
        assertTrue(pool.instances.isEmpty())
    }

    @Test
    fun `a save from inside names the tile outside and ends nothing`() {
        val lair = Lair()
        val player = player()
        val copy = lair.open(player)
        assertEquals(lair.outside, player.dynamicMap!!.getRecoveryPosition(player))
        assertSame(copy, LairCopy.of(player))
        assertFalse(copy.isClosed)
    }

    @Test
    fun `a logout or a lost connection puts the player outside`() {
        val lair = Lair()
        val player = player()
        lair.open(player)
        // What LogoutService does before it saves.
        player.dynamicMap!!.remove(player)
        assertEquals(lair.outside, player.position)
        assertEquals("closed", lair.events.last())
    }

    @Test
    fun `a group shares one copy until the last one is out, and others get their own`() {
        val lair = Lair(capacity = 3)
        val (leader, friend, bot, late) = List(4) { player() }
        val copy = lair.open(leader)
        assertTrue(copy.join(friend))
        assertTrue(copy.join(bot))
        assertFalse(copy.join(bot))
        assertFalse(copy.join(late))
        assertNull(late.dynamicMap)
        val other = lair.open(late)
        assertNotSame(copy, other)
        assertNotSame(copy.map.assignedSpace, other.map.assignedSpace)
        assertEquals(setOf(leader, friend, bot), copy.players)

        copy.leave(leader)
        friend.move(respawn)
        tick()
        assertFalse(copy.isClosed)
        assertSame(copy, LairCopy.of(bot))
        assertTrue(copy.join(leader))
        copy.leave(leader)
        copy.leave(bot)
        assertTrue(copy.isClosed)
        assertFalse(copy.join(leader))
        tick()
        assertEquals(setOf(other.map), pool.instances)
    }

    @Test
    fun `a lair that fails to open leaves no map behind`() {
        val lair = object : PrivateLair() {
            override val southWest = Position(3080, 9800)
            override val northEast = Position(3103, 9823)
            override val arrival = Position(3091, 9815)
            override val outside = Position(3095, 9832)
            override fun opened(copy: LairCopy) = error("no boss today")
        }
        assertThrows(IllegalStateException::class.java) { lair.open(player()) }
        assertTrue(pool.instances.isEmpty())
    }

    @Test
    fun `somebody beside the copy is put outside as well`() {
        val lair = Lair()
        val player = player()
        val copy = lair.open(player)
        player.move(copy.map.assignedSpace.abs())
        assertEquals(lair.outside, player.position)
        assertNull(LairCopy.of(player))
    }

    @Test
    fun `a hundred lairs in a row leave no map behind`() {
        val lair = Lair()
        val player = player()
        repeat(100) {
            val copy = lair.open(player)
            assertNotNull(copy.map.assignedSpace)
            if (it % 2 == 0) copy.leave(player) else player.move(respawn)
            tick()
            assertTrue(pool.instances.isEmpty())
        }
        assertEquals(100, lair.events.count { it == "closed" })
    }

    @Test
    fun `a player who enters a second lair leaves the first`() {
        val lair = Lair()
        val player = player()
        val first = lair.open(player)
        val second = lair.open(player)
        assertTrue(first.isClosed)
        assertSame(second, LairCopy.of(player))
        assertEquals(lair.arrival, second.real(player.position))
        tick()
        assertEquals(setOf(second.map), pool.instances)
    }

    @Test
    fun `the copy has the chunks of the lair in its middle and nothing else`() {
        val palette = LairCopy.palette(Lair())
        val used = ArrayList<Triple<Int, Int, Int>>()
        palette.forEach { x, y, z -> if (palette.getChunk(x, y, z) != null) used += Triple(x, y, z) }
        assertEquals((5..7).flatMap { x -> (5..7).map { y -> Triple(x, y, 0) } }.toSet(), used.toSet())
        assertEquals(Position(3080, 9800).chunk, palette.getChunk(5, 5, 0).chunk)
        assertThrows(IllegalArgumentException::class.java) { LairCopy.palette(Lair(northEast = Position(3190, 9823))) }
    }
}
