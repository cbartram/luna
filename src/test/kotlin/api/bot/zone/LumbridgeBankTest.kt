package api.bot.zone

import io.luna.game.model.Position
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The banks of the Lumbridge zone.
 *
 * @author cbartram
 */
class LumbridgeBankTest {

    @Test
    fun lumbridgeBanksAtTheCastleAndAtDraynor() {
        assertEquals(listOf(Position(3208, 3221, 2), Position(3209, 3221, 2)),
                     Zone.LUMBRIDGE.bankAnchors.filter { it.z == 2 })
        assertTrue(Zone.LUMBRIDGE.bankAnchors.containsAll(Zone.DRAYNOR.bankAnchors))
    }
}
