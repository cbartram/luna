package game.skill.slayer

import api.bot.script.InventoryProductionFixtures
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
 * Checks the assignments of the Kraken Cove and that only they open its monsters to attacks.
 *
 * @author cbartram
 */
class KrakenCoveTest {

    companion object {

        @JvmStatic
        @BeforeAll
        fun setUp() = InventoryProductionFixtures.initialize()
    }

    @Test
    fun mastersAssignTheMonstersOfTheCove() {
        assertEquals(listOf(SlayerMaster.CHAELDAR, SlayerMaster.DURADEL),
                     SlayerMaster.entries.filter { SlayerTaskType.CAVE_KRAKEN in it.types })
        assertEquals(listOf(SlayerMaster.DURADEL),
                     SlayerMaster.entries.filter { SlayerTaskType.WATERFIEND in it.types })
        assertEquals(87, SlayerTaskType.CAVE_KRAKEN.level)
    }

    @Test
    fun onlyTheTaskOpensTheCove() {
        for ((type, id) in listOf(SlayerTaskType.CAVE_KRAKEN to ImportedNpcs.npc(492),
                                  SlayerTaskType.CAVE_KRAKEN to ImportedNpcs.npc(493),
                                  SlayerTaskType.WATERFIEND to ImportedNpcs.npc(2916))) {
            val place = TaskOnlyAreas.PLACES.first { it.holds(id, Position(2270, 9990)) }
            assertTrue(place.opens(id, type.npcs))
            assertFalse(place.opens(id, SlayerTaskType.ABYSSAL_DEMON.npcs))
        }
    }

    @Test
    fun botsDoNotDrawTheNewTasks() {
        for (type in listOf(SlayerTaskType.CAVE_KRAKEN, SlayerTaskType.WATERFIEND)) {
            val bot = InventoryProductionFixtures.bot()
            `when`(bot.combatLevel).thenReturn(126)
            assertFalse(SlayerScriptFactory.canPrepareAssignment(bot, type))
        }
    }
}
