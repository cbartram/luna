package game.player.command

import api.bot.script.InventoryProductionFixtures
import api.drops.DropMultipliers
import api.drops.DropTableHandler
import api.predef.*
import com.google.common.collect.ImmutableList
import io.luna.game.model.def.NpcDefinition
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * Checks what `::droprate` changes and answers.
 *
 * @author cbartram
 */
class DropRateCommandTest {

    companion object {
        private const val WHIP = 4151

        /** An NPC of the game without a drop table of its own. */
        private const val NPC = NpcDefinition.SIZE - 3
    }

    private fun run(text: String) = DropRateCommand.run(text.split(" ").filter { it.isNotBlank() })

    private fun chance() = DropTableHandler.getDropTable(NPC)!!.single().chance

    @BeforeEach
    fun table() {
        InventoryProductionFixtures.initialize()
        if (NpcDefinition.ALL.get(NPC).isEmpty) {
            NpcDefinition.ALL.storeDefinition(NpcDefinition(NPC, "Whip fixture", "", 1, -1, -1, -1, -1, -1, 32,
                ImmutableList.of(), false, 1, null))
        }
        if (DropTableHandler.getDropTable(NPC) == null) {
            DropTableHandler.createNpc(NPC) { table { WHIP x 1 chance 0.01 } }
        }
        DropTableHandler.chosenUniques = mapOf(NPC to setOf(WHIP))
        DropTableHandler.multipliers = DropMultipliers()
    }

    @AfterEach
    fun reset() {
        DropTableHandler.chosenUniques = emptyMap()
        DropTableHandler.multipliers = DropMultipliers()
    }

    @Test
    fun oneNumberIsForEveryMonster() {
        assertEquals(listOf("Unique drops are now 5x as common as normal."), run("5"))
        assertEquals(0.05, chance(), 1e-9)
        assertEquals(listOf("Unique drops are 5x as common as normal."), run(""))
    }

    @Test
    fun aResetGoesBackToTheSettings() {
        val configured = DropMultipliers.configured()
        run("7")
        assertEquals("Unique drops are now ${DropMultipliers.format(configured.everywhere)} as common as normal.",
            run("reset").first())
        assertEquals(configured.everywhere, DropTableHandler.multipliers.everywhere)
        assertEquals(configured.monsters, DropTableHandler.multipliers.monsters)
    }

    @Test
    fun aMonsterCanBeNamed() {
        val name = npcDef(NPC).name
        assertEquals(listOf("$name now drops its uniques (1) 10x as often as normal."), run("10x $NPC"))
        assertEquals(0.1, chance(), 1e-9)
        assertEquals(listOf("Unique drops are now 2x as common as normal.",
            "Monsters with a multiplier of their own: 1. See ::droprate."), run("2"))
        assertEquals(0.1, chance(), 1e-9)
        assertEquals(listOf("Unique drops are 2x as common as normal.", "${name.lowercase()} 10x"), run(""))
        assertEquals(listOf("$name now drops its uniques (1) 2x as often as normal."), run("RESET $NPC"))
        assertEquals(0.02, chance(), 1e-9)
    }

    @Test
    fun whatMakesNoSenseChangesNothing() {
        for (text in listOf("-1", "abc", "1001", "nan", "infinity", "goblin 5")) {
            assertTrue(run(text).single().startsWith("Usage: "), text)
        }
        assertEquals(listOf("There is no NPC called 'no such monster'."), run("5 no such monster"))
        DropTableHandler.chosenUniques = mapOf(NPC to emptySet())
        assertEquals(listOf("${npcDef(NPC).name} has no unique drops."), run("5 $NPC"))
        assertEquals(1.0, DropTableHandler.multipliers.everywhere)
        assertEquals(emptyMap<String, Double>(), DropTableHandler.multipliers.monsters)
    }
}
