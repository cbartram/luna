package game.skill.slayer

import api.bot.script.InventoryProductionFixtures
import com.google.gson.Gson
import engine.bot.coordinator.skill.SlayerScriptFactory
import io.luna.util.parser.impl.ImportedNpcs
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

/**
 * Checks the ankou assignment: who gives it, what counts, how it is saved and that bots are never left with it.
 *
 * @author cbartram
 */
class AnkouTaskTest {

    companion object {

        @JvmStatic
        @BeforeAll
        fun setUp() = InventoryProductionFixtures.initialize()
    }

    @Test
    fun vannakaDuradelAndKrystiliaAssignAnkous() {
        val masters = SlayerMaster.entries.filter { master -> SlayerTaskType.ANKOU in master.types }
        assertEquals(listOf(SlayerMaster.VANNAKA, SlayerMaster.DURADEL, SlayerMaster.KRYSTILIA), masters)
    }

    @Test
    fun theAnkousOfTheCaveCount() {
        assertTrue(SlayerTaskType.ANKOU.npcs.containsAll((2517..2519).map { ImportedNpcs.npc(it) }))
    }

    @Test
    fun savedTasksKeepTheirNames() {
        val gson = Gson()
        val old = gson.fromJson("""{"task":"FIRE_GIANT","assignee":"DURADEL","remaining":4}""",
                                ActiveSlayerTask::class.java)
        assertEquals(SlayerTaskType.FIRE_GIANT, old.task)
        assertTrue(gson.toJson(ActiveSlayerTask(SlayerTaskType.ANKOU, SlayerMaster.DURADEL, 4))
            .contains("\"ANKOU\""))
    }

    @Test
    fun botsDoNotDrawAnkousAndTradeThemIn() {
        val bot = InventoryProductionFixtures.bot()
        assertFalse(SlayerScriptFactory.hasReadyCamp(bot, SlayerTaskType.ANKOU))
        assertFalse(SlayerScriptFactory.canPrepareAssignment(bot, SlayerTaskType.ANKOU))
        assertTrue(SlayerScriptFactory.shouldReplaceAtTurael(bot,
            ActiveSlayerTask(SlayerTaskType.ANKOU, SlayerMaster.DURADEL, 4)))
    }
}
