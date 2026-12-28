package game.combat.specialAttacks

import api.bot.script.InventoryProductionFixtures
import api.combat.specialAttack.SpecialAttackHandler
import api.combat.specialAttack.dsl.SpecialAttackDataReceiver
import io.luna.game.model.item.Equipment.EquipmentBonus
import io.luna.game.model.mob.combat.SpecialAttackType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

/**
 * Checks the accuracy of the dragon scimitar special attack.
 *
 * @author cbartram
 */
class DragonScimitarSpecialTest {

    companion object {

        @JvmStatic
        @BeforeAll
        fun setUp() {
            InventoryProductionFixtures.initializeCombat()
            Class.forName("game.combat.specialAttacks.DragonScimitar").getConstructor(Array<String>::class.java)
                .newInstance(emptyArray<String>() as Any)
        }
    }

    @Test
    fun severRollsAQuarterMoreAccuracyAgainstSlashDefence() {
        val field = SpecialAttackHandler::class.java.getDeclaredField("specialAttacks").apply { isAccessible = true }
        val receiver = (field.get(SpecialAttackHandler) as Map<*, *>)[SpecialAttackType.DRAGON_SCIMITAR]
                as SpecialAttackDataReceiver
        assertEquals(125, receiver.attackRollPercent)
        assertEquals(EquipmentBonus.SLASH_DEFENCE, receiver.meleeDefenceBonus)
    }
}
