package game.skill.slayer

import api.bot.script.InventoryProductionFixtures
import api.predef.slayer
import engine.bot.coordinator.skill.SlayerScriptFactory
import io.luna.game.model.Position
import io.luna.util.parser.impl.ImportedNpcs
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`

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
    fun botsOfAnyLevelDoNotDrawSmokeDevilsAndTradeThemIn() {
        val bot = InventoryProductionFixtures.bot()
        `when`(bot.slayer.level).thenReturn(99)
        `when`(bot.slayer.staticLevel).thenReturn(99)
        `when`(bot.combatLevel).thenReturn(126)
        assertFalse(SlayerScriptFactory.hasReadyCamp(bot, SlayerTaskType.SMOKE_DEVIL))
        assertFalse(SlayerScriptFactory.canPrepareAssignment(bot, SlayerTaskType.SMOKE_DEVIL))
        assertTrue(SlayerScriptFactory.shouldReplaceAtTurael(bot,
            ActiveSlayerTask(SlayerTaskType.SMOKE_DEVIL, SlayerMaster.DURADEL, 4)))
    }
}
