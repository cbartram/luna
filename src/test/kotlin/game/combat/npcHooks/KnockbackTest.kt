package game.combat.npcHooks

import io.luna.game.model.Direction
import io.luna.game.model.Position
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * Checks where somebody lands who is thrown back.
 *
 * @author cbartram
 */
class KnockbackTest {

    private val start = Position(3090, 9800)

    @Test
    fun `a flight ends after its tiles`() {
        assertEquals(Position(3090, 9805), Knockback.landing(start, Direction.NORTH, 5) { _, _ -> true })
        assertEquals(Position(3087, 9797), Knockback.landing(start, Direction.SOUTH_WEST, 3) { _, _ -> true })
    }

    @Test
    fun `a wall ends a flight early, and one right behind stops it`() {
        assertEquals(Position(3092, 9800), Knockback.landing(start, Direction.EAST, 5) { from, _ -> from.x < 3092 })
        assertEquals(start, Knockback.landing(start, Direction.EAST, 5) { _, _ -> false })
    }
}
