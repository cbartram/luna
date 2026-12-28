package game.bot.scripts.combat

import api.bot.action.PkFinisher
import api.bot.script.InventoryProductionFixtures
import api.combat.specialAttack.SpecialAttackHandler
import game.skill.mining.Pickaxe
import game.skill.woodcutting.cutTree.Axe
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

/**
 * Checks the special attack weapon a bot picks against a player.
 *
 * @author cbartram
 */
class PlayerSpecialWeaponTest {

    companion object {

        @JvmStatic
        @BeforeAll
        fun setUp() {
            InventoryProductionFixtures.initializeCombat()
            Class.forName("game.combat.specialAttacks.DragonAxe").getConstructor(Array<String>::class.java)
                .newInstance(emptyArray<String>() as Any)
        }
    }

    private val dragonAxe = Axe.DRAGON.id
    private val dragonPickaxe = Pickaxe.DRAGON.id
    private val dragonDagger = 5698
    private val whip = 4151
    private val specials = setOf(dragonAxe, dragonPickaxe, dragonDagger, whip)

    @Test
    fun aWornDragonAxeIsNoFinisher() {
        assertTrue(Axe.DRAGON.id in SpecialAttackHandler.getAllWeaponIds())
        assertFalse(PkFinisher.canSpec(Axe.DRAGON.id, 100))
    }

    @Test
    fun aDragonAxeIsNeverPicked() {
        assertNull(CombatBotScript.playerSpecialWeapon(dragonAxe, listOf(dragonAxe, dragonPickaxe), specials))
        assertEquals(dragonDagger,
                     CombatBotScript.playerSpecialWeapon(whip, listOf(dragonAxe, dragonDagger), specials))
        assertEquals(whip, CombatBotScript.playerSpecialWeapon(whip, listOf(dragonAxe), specials))
    }
}
