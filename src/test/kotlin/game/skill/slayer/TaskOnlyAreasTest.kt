package game.skill.slayer

import api.bot.script.InventoryProductionFixtures
import game.skill.slayer.Slayer.activeSlayerTask
import io.luna.game.model.Position
import io.luna.game.model.mob.Npc
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

/**
 * Checks who may attack the monsters of a task only place.
 *
 * @author cbartram
 */
class TaskOnlyAreasTest {

    companion object {

        @JvmStatic
        @BeforeAll
        fun setUp() = InventoryProductionFixtures.initialize()

        private const val FIRE_GIANT = 110
        private val INSIDE = Position(2400, 9790)
        private val OUTSIDE = Position(2575, 9880)
    }

    private fun npc(id: Int, position: Position): Npc {
        val npc = mock(Npc::class.java)
        `when`(npc.id).thenReturn(id)
        `when`(npc.position).thenReturn(position)
        return npc
    }

    private fun task(type: SlayerTaskType) = ActiveSlayerTask(type, SlayerMaster.DURADEL, 10)

    @Test
    fun monstersAreHeldBackWithoutATask() {
        val player = InventoryProductionFixtures.bot()
        val message = TaskOnlyAreas.failureMessage(player, npc(FIRE_GIANT, INSIDE))
        assertNotNull(message)
        assertTrue(message!!.startsWith("Nieve"))
        assertFalse(TaskOnlyAreas.permits(player, npc(FIRE_GIANT, INSIDE)))
    }

    @Test
    fun onlyTheAssignedMonsterCanBeAttacked() {
        val player = InventoryProductionFixtures.bot()
        player.activeSlayerTask = task(SlayerTaskType.HELLHOUND)
        assertFalse(TaskOnlyAreas.permits(player, npc(FIRE_GIANT, INSIDE)))
        player.activeSlayerTask = task(SlayerTaskType.FIRE_GIANT)
        assertNull(TaskOnlyAreas.failureMessage(player, npc(FIRE_GIANT, INSIDE)))
    }

    @Test
    fun otherPlacesAndOtherNpcsStayOpen() {
        val player = InventoryProductionFixtures.bot()
        assertTrue(TaskOnlyAreas.permits(player, npc(FIRE_GIANT, OUTSIDE)))
        assertTrue(TaskOnlyAreas.permits(player, npc(1, INSIDE)))
        assertTrue(TaskOnlyAreas.permits(player, player))
    }

    @Test
    fun everyPlaceNamesMonsters() {
        TaskOnlyAreas.PLACES.forEach { assertTrue(it.npcs.isNotEmpty(), it.guardian) }
        assertEquals(1, TaskOnlyAreas.PLACES.count { it.holds(FIRE_GIANT, INSIDE) })
    }
}
