package game.combat

import api.bot.script.InventoryProductionFixtures
import io.luna.game.model.def.EquipmentDefinition
import io.luna.game.model.item.GodAlignment
import io.luna.game.model.item.Item
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

/**
 * Checks the rune armour of Bandos: it soothes the Bandos army, and it is the rune armour of Zamorak in all else.
 *
 * @author cbartram
 */
class BandosArmourTest {

    companion object {

        /** The full helm, platebody, platelegs, plateskirt and kiteshield of Bandos, each with that of Zamorak. */
        private val PIECES = mapOf(8203 to 2657, 8205 to 2653, 8207 to 2655, 8209 to 3478, 8211 to 2659)

        @JvmStatic
        @BeforeAll
        fun setUp() = InventoryProductionFixtures.initializeCombat()
    }

    @Test
    fun everyPieceIsOfBandos() {
        for (piece in PIECES.keys) {
            // The mask that the aggression of the armies asks for is the same for a worn and a carried container.
            val container = InventoryProductionFixtures.bot().inventory
            assertFalse(container.hasGodEquipment(GodAlignment.BANDOS))

            check(container.add(Item(piece)))

            assertTrue(container.hasGodEquipment(GodAlignment.BANDOS), "$piece")
        }
    }

    @Test
    fun everyPieceWearsLikeThatOfZamorak() {
        for ((bandos, zamorak) in PIECES) {
            val piece = EquipmentDefinition.ALL.get(bandos).orElseThrow()
            val other = EquipmentDefinition.ALL.get(zamorak).orElseThrow()
            assertEquals(other.index, piece.index)
            assertEquals((0..11).map(other::getBonus), (0..11).map(piece::getBonus))
            assertTrue(bandos in EquipmentDefinition.NOT_BOT_GEAR)
        }
    }
}
