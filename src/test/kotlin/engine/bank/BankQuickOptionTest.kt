package engine.bank

import com.google.common.collect.ImmutableList
import io.luna.game.model.def.GameObjectDefinition
import io.luna.game.model.def.VarpChildDefinition
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import java.util.OptionalInt

/**
 * Checks which options of a booth open the bank at once.
 *
 * @author cbartram
 */
class BankQuickOptionTest {

    private fun booth(vararg actions: String) =
        GameObjectDefinition(1, "Bank booth", "", 1, 1, 0, true, true, true, OptionalInt.empty(),
                             ImmutableList.copyOf(actions), false, mock(VarpChildDefinition::class.java))

    @Test
    fun theSecondOptionOpensBoothsOfBothMaps() {
        assertTrue(Banking.hasQuickOption(booth("Use", "Use-quickly", "null")))
        assertTrue(Banking.hasQuickOption(booth("null", "Bank", "Collect")))
        assertFalse(Banking.hasQuickOption(booth("Use", "null", "Collect")))
        assertFalse(Banking.hasQuickOption(booth("Bank", "null", "null")))
    }
}
