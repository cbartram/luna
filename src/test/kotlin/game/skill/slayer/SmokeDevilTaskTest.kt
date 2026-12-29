package game.skill.slayer

import api.bot.script.InventoryProductionFixtures
import io.luna.game.model.Position
import io.luna.util.parser.impl.ImportedNpcs
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

/**
 * Checks the smoke devil assignment and that only it opens the smoke devils to attacks.
 *
 * @author cbartram
 */
class SmokeDevilTaskTest {

    companion object {

        @JvmStatic
        @BeforeAll
        fun setUp() = InventoryProductionFixtures.initialize()
    }

    @Test
    fun duradelAssignsSmokeDevils() {
        assertEquals(listOf(SlayerMaster.DURADEL),
                     SlayerMaster.entries.filter { SlayerTaskType.SMOKE_DEVIL in it.types })
        assertEquals(93, SlayerTaskType.SMOKE_DEVIL.level)
    }

    @Test
    fun onlyTheTaskOpensTheSmokeDevils() {
        val id = ImportedNpcs.npc(498)
        val place = TaskOnlyAreas.PLACES.first { it.holds(id, Position(2400, 9440)) }
        assertTrue(place.opens(id, SlayerTaskType.SMOKE_DEVIL.npcs))
        assertFalse(place.opens(id, SlayerTaskType.DUST_DEVIL.npcs))
        assertFalse(place.holds(id, Position(2400, 9480)))
    }

    @Test
    fun botsWithoutSlayerLevelAreNeverLeftWithIt() {
        val bot = InventoryProductionFixtures.bot()
        assertTrue(engine.bot.coordinator.skill.SlayerScriptFactory.shouldReplaceAtTurael(bot,
            ActiveSlayerTask(SlayerTaskType.SMOKE_DEVIL, SlayerMaster.DURADEL, 4)))
    }
}
