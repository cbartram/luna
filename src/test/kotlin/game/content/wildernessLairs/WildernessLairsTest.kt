package game.content.wildernessLairs

import api.predef.*
import io.luna.game.model.mob.Player
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify

class WildernessLairsTest {

    private val way = WildernessLairs.ENTRANCES.first()

    @Test
    fun `an entrance stays shut to players`() {
        val plr = mock(Player::class.java)
        `when`(plr.rights).thenReturn(RIGHTS_PLAYER)

        WildernessLairs.enter(plr, way)

        verify(plr).sendMessage(WildernessLairs.CLOSED)
        verify(plr, never()).move(way.to)
    }

    @Test
    fun `staff walk in`() {
        val plr = mock(Player::class.java)
        `when`(plr.rights).thenReturn(RIGHTS_MOD)

        WildernessLairs.enter(plr, way)

        verify(plr).move(way.to)
    }

    @Test
    fun `every entrance has its own object tile`() {
        val ways = WildernessLairs.ENTRANCES + WildernessLairs.EXITS
        assertEquals(ways.size, ways.map { it.obj }.toSet().size)
    }
}
