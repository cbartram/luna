package game.skill

import api.bot.script.InventoryProductionFixtures
import api.predef.*
import game.skill.farming.herb.HerbPatchLocation
import game.skill.farming.herb.HerbSeed
import game.skill.mining.Ore
import io.luna.game.model.`object`.GameObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

/**
 * Checks that levels boosted above 99 count as 99 for the chance of success in gathering skills.
 *
 * @author cbartram
 */
class GatheringLevelCapTest {

    companion object {

        @JvmStatic
        @BeforeAll
        fun setUp() = InventoryProductionFixtures.initialize()
    }

    @Test
    fun aBoostedMiningLevelDoesNotMineFasterThanLevel99() {
        val plr = InventoryProductionFixtures.bot()
        val skill = plr.skill(SKILL_MINING)
        // High enough that the success formula would never fail without the cap.
        `when`(skill.level).thenReturn(10_000)
        val rock = mock(GameObject::class.java)
        assertTrue((1..2000).any { Ore.COAL.mine(plr, rock) == null })
    }

    @Test
    fun aBoostedFarmingLevelDoesNotSaveMoreHarvestLives() {
        val patch = HerbPatchLocation.FALADOR.createPatch()
        patch.plant(HerbSeed.RANARR, System.currentTimeMillis())
        assertEquals(patch.chanceToSave(99), patch.chanceToSave(102), 0.0)
    }
}
