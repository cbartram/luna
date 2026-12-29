package game.skill.slayer

import api.bot.script.InventoryProductionFixtures
import api.bot.zone.SubZone
import game.bot.scripts.combat.npc.CampRules
import io.luna.game.model.Position
import io.luna.game.model.mob.Npc
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

/**
 * The cave above the steps of the Fremennik Slayer Dungeon, whose kurasks are only for a Slayer task.
 *
 * @author cbartram
 */
class FremennikKuraskCaveTest {

    companion object {

        @JvmStatic
        @BeforeAll
        fun setUp() = InventoryProductionFixtures.initialize()

        private const val KURASK = 1608
        private const val JELLY = 1637

        private val UPSTAIRS = listOf(Position(2699, 9977), Position(2704, 9959), Position(2716, 9964))
        private val NORTH_OF_THE_STEPS = listOf(Position(2694, 9995), Position(2699, 10001), Position(2701, 9996))
    }

    private val cave = TaskOnlyAreas.PLACES.first { it.guardian == "Jelly" }

    private fun npc(position: Position): Npc {
        val npc = mock(Npc::class.java)
        `when`(npc.basePosition).thenReturn(position)
        return npc
    }

    @Test
    fun onlyTheKurasksAboveTheStepsAreHeldBack() {
        UPSTAIRS.forEach { assertTrue(cave.holds(KURASK, it), "$it") }
        NORTH_OF_THE_STEPS.forEach { assertFalse(cave.holds(KURASK, it), "$it") }
        assertFalse(cave.holds(JELLY, UPSTAIRS.first()))
    }

    @Test
    fun theCaveOpensWithAKuraskTaskAlone() {
        assertTrue(cave.opens(KURASK, SlayerTaskType.KURASK.npcs))
        assertFalse(cave.opens(KURASK, SlayerTaskType.TUROTH.npcs))
    }

    @Test
    fun botsStayWithTheKurasksThatTheyCanWalkTo() {
        val zone = SubZone.FREMENNIK_SLAYER_DUNGEON
        UPSTAIRS.forEach { assertFalse(CampRules.isSpawn(zone, npc(it)), "$it") }
        NORTH_OF_THE_STEPS.forEach { assertTrue(CampRules.isSpawn(zone, npc(it)), "$it") }
    }
}
