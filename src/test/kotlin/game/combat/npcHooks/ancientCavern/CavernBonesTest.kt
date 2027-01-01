package game.combat.npcHooks.ancientCavern

import api.bot.script.InventoryProductionFixtures
import game.combat.npcHooks.ancientCavern.CavernBones.Outcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

/**
 * Checks the shares and the damage of a rummage in the bones of the Ancient Cavern.
 *
 * @author cbartram
 */
class CavernBonesTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun setUp() = InventoryProductionFixtures.initialize()
    }

    @Test
    fun halfOfTheRummagesRaiseASkeleton() {
        val outcomes = (0 until CavernBones.SHARES).groupingBy(CavernBones::outcome).eachCount()
        assertEquals(202, CavernBones.SHARES)
        assertEquals(Outcome.entries.associateWith { it.share }, outcomes)
        assertEquals(CavernBones.SHARES / 2, outcomes[Outcome.SKELETON])
    }

    @Test
    fun theBonesHurtButNeverKill() {
        assertEquals(4, CavernBones.damage(99, 0))
        assertEquals(22, CavernBones.damage(99, 19))
        assertEquals(4, CavernBones.damage(5, 19))
        assertEquals(1, CavernBones.damage(2, 19))
        assertEquals(0, CavernBones.damage(1, 19))
    }
}
