package api.bot.boss

import io.luna.game.model.Direction
import io.luna.game.model.Position
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Tests where bots step when something is about to hit their tile.
 *
 * @author cbartram
 */
class BossDodgeTest {

    private val stand = Position(2977, 3697)

    private fun around(tile: Position, reach: Int) =
        (-reach..reach).flatMap { x -> (-reach..reach).map { y -> tile.translate(x, y) } }.toSet()

    private val everywhere = { _: Position, _: Direction -> true }

    @Test
    fun `one step is enough for a single tile`() {
        val boss = stand.translate(5, 0)
        val refuge = BossDodge.refuge(stand, setOf(stand), boss, 7, everywhere)!!
        assertEquals(1, refuge.computeLongestDistance(stand))
        assertTrue(refuge.computeLongestDistance(boss) <= 7)
    }

    @Test
    fun `two steps lead out of an explosion`() {
        val warned = around(stand, 1)
        val refuge = BossDodge.refuge(stand, warned, null, 7, everywhere)!!
        assertEquals(2, refuge.computeLongestDistance(stand))
        assertFalse(refuge in warned)
    }

    @Test
    fun `a fighter stays beside the boss and never steps onto him`() {
        val boss = stand.translate(0, 1)
        val refuge = BossDodge.refuge(stand, setOf(stand), boss, 1, everywhere)!!
        assertNotEquals(boss, refuge)
        assertTrue(refuge.computeLongestDistance(boss) == 1)
        assertTrue(refuge.x == boss.x || refuge.y == boss.y)
    }

    @Test
    fun `walls keep a bot where it is`() {
        assertNull(BossDodge.refuge(stand, setOf(stand), null, 7) { _, _ -> false })
        val north = BossDodge.refuge(stand, setOf(stand), null, 7) { _, direction -> direction == Direction.NORTH }
        assertEquals(stand.translate(0, 1), north)
    }
}
