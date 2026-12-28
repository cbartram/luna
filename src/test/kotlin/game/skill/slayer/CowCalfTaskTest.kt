package game.skill.slayer

import api.bot.script.InventoryProductionFixtures
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

/**
 * Checks which monsters count for a cow task.
 *
 * @author cbartram
 */
class CowCalfTaskTest {

    companion object {

        @JvmStatic
        @BeforeAll
        fun setUp() = InventoryProductionFixtures.initialize()
    }

    @Test
    fun cowCalvesCountForACowTask() {
        assertTrue(SlayerTaskType.COW.npcs.containsAll(listOf(1766, 1768, 2310)))
    }
}
