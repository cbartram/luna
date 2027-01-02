package game.combat.npcHooks

import io.luna.game.model.Position
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Tests which tiles count as about to be hit.
 *
 * @author cbartram
 */
class WarnedTilesTest {

    private val tile = Position(2979, 3840)

    @Test
    fun `a warning ends with the hit`() {
        WarnedTiles.warn(listOf(tile), 0, 1_000, 5)
        assertEquals(setOf(tile), WarnedTiles.near(tile, 1_004))
        assertTrue(WarnedTiles.near(tile, 1_005).isEmpty())
    }

    @Test
    fun `it covers everything in reach and nobody far away sees it`() {
        WarnedTiles.warn(listOf(tile), 1, 2_000, 4)
        assertEquals(9, WarnedTiles.near(tile.translate(3, 0), 2_000).size)
        assertTrue(WarnedTiles.near(tile.translate(60, 0), 2_000).isEmpty())
        assertTrue(WarnedTiles.near(tile, 2_004).isEmpty())
    }

    @Test
    fun `a single tile can be taken back without the others`() {
        val other = tile.translate(1, 0)
        WarnedTiles.warn(listOf(tile, other), 0, 3_000, 5)
        WarnedTiles.withdraw(listOf(tile))
        assertEquals(setOf(other), WarnedTiles.near(tile, 3_000))
        WarnedTiles.withdraw(listOf(other))
        assertTrue(WarnedTiles.near(tile, 3_000).isEmpty())
    }
}
