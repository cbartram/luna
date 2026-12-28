package game.skill.herblore

import api.bot.script.InventoryProductionFixtures
import game.skill.guide.data.herbloreGuide
import game.skill.herblore.makePotion.FinishedPotion
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

/**
 * Checks the experience of weapon poison(+) and the weapon poisons of the skill guide.
 *
 * @author cbartram
 */
class WeaponPoisonTest {

    companion object {

        @JvmStatic
        @BeforeAll
        fun setUp() = InventoryProductionFixtures.initialize()
    }

    @Test
    fun weaponPoisonPlusGives190Experience() {
        assertEquals(190.0, FinishedPotion.WEAPON_POISON_EXTRA_STRONG.exp, 0.0)
    }

    @Test
    fun theSkillGuideListsTheWeaponPoisonsAtTheirLevels() {
        val rows = herbloreGuide.categories.flatMap { it.entries }.map { it.level to it.item }
        for (potion in listOf(FinishedPotion.WEAPON_POISON, FinishedPotion.WEAPON_POISON_EXTRA_STRONG,
                              FinishedPotion.WEAPON_POISON_SUPER_STRONG)) {
            assertEquals(1, rows.count { it == potion.level to potion.id }, potion.name)
        }
    }
}
