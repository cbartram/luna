package game.content.miningCamp

import io.luna.game.model.Position
import io.luna.game.model.def.EquipmentDefinition
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.util.parser.impl.EquipmentDefinitionFileParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

/**
 * What the guards of the desert mining camp take offence at.
 *
 * @author cbartram
 */
class MiningCampGuardsTest {

    private fun wearing(vararg items: Pair<Int, Int>): Player {
        val player = mock(Player::class.java)
        val equipment = mock(Equipment::class.java)
        for ((slot, id) in items) {
            val item = mock(Item::class.java)
            `when`(item.equipDef).thenReturn(EquipmentDefinition.ALL.get(id).orElseThrow())
            `when`(equipment.get(slot)).thenReturn(item)
        }
        `when`(player.equipment).thenReturn(equipment)
        return player
    }

    @Test
    fun theClothesOfSlavesAndOfTheDesertAreNoArmour() {
        assertNull(MiningCampGuards.shout(wearing()))
        assertNull(MiningCampGuards.shout(wearing(Equipment.CHEST to 1844, Equipment.LEGS to 1845,
                                                  Equipment.BOOTS to 1846)))
        assertNull(MiningCampGuards.shout(wearing(Equipment.CHEST to 1833, Equipment.LEGS to 1835,
                                                  Equipment.BOOTS to 1837)))
    }

    @Test
    fun aWeaponOrArmourIsCalledOut() {
        assertEquals("Hey - you with the weapon!", MiningCampGuards.shout(wearing(Equipment.WEAPON to 1265)))
        assertEquals("Hey - you with the armour!", MiningCampGuards.shout(wearing(Equipment.CHEST to 1129)))
    }

    @Test
    fun theGuardsMindOnlyTheInsideOfTheCamp() {
        assertTrue(MiningCampGuards.inCamp(Position(3286, 3036, 1)))
        assertTrue(MiningCampGuards.inCamp(Position(3301, 3022)))
        assertFalse(MiningCampGuards.inCamp(Position(3270, 3028)))
    }

    companion object {
        @JvmStatic
        @BeforeAll
        fun loadEquipment() {
            if (EquipmentDefinition.ALL.size == 0) EquipmentDefinitionFileParser().run()
        }
    }
}
