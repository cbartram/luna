package api.bot.action.prayer

import io.luna.game.model.Position
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Checks which altar a bot goes to before a trip to a lair. Without one it drinks at the bank.
 *
 * @author cbartram
 */
class BotPrayerRestorationFloorTest {

    private val bank = Position(3185, 3436)

    private fun may(altar: Position, failed: Set<Position> = emptySet()) =
        BotPrayerRestoration.mayRecharge(altar, bank, 80, failed)

    @Test
    fun `an altar upstairs is none for a bot at the bank`() {
        assertFalse(may(Position(3208, 3494, 1)))
    }

    @Test
    fun `an altar that failed once is left alone`() {
        val altar = Position(3208, 3494)
        assertTrue(may(altar))
        assertFalse(may(altar, setOf(altar)))
    }
}
