package game.obj.crossings

import api.bot.script.InventoryProductionFixtures
import engine.obj.KnownStairs
import engine.spawn.NewerMap
import game.skill.agility.shortcut.AgilityShortcut
import game.skill.slayer.ActiveSlayerTask
import game.skill.slayer.Slayer.activeSlayerTask
import game.skill.slayer.SlayerMaster
import game.skill.slayer.SlayerTaskType
import game.skill.slayer.TaskOnlyAreas
import io.luna.game.model.Position
import io.luna.game.model.collision.CollisionFlag
import io.luna.game.model.mob.Npc
import io.luna.game.model.`object`.GameObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

/**
 * Checks the stairs, the shortcuts and the task only upper level of the Taverley Dungeon.
 *
 * @author cbartram
 */
class TaverleyDungeonTest {

    companion object {

        @JvmStatic
        @BeforeAll
        fun setUp() = InventoryProductionFixtures.initialize()

        private const val BLACK_DRAGON = 54
        private const val BLUE_DRAGON = 55
        private const val BABY_BLUE_DRAGON = 52
        private const val BABY_BLACK_DRAGON = 3376
    }

    private val map by lazy { NewerMap(setOf(43 to 153, 44 to 153, 45 to 153, 46 to 153)) }

    private fun npc(id: Int, position: Position): Npc {
        val npc = mock(Npc::class.java)
        `when`(npc.id).thenReturn(id)
        `when`(npc.position).thenReturn(position)
        return npc
    }

    private fun free(tile: Position): Boolean {
        val solid = CollisionFlag.LOC or CollisionFlag.GROUND_DECOR or CollisionFlag.BLOCK_WALK
        return map.flags(tile.x, tile.y, tile.z) and solid == 0
    }

    private fun refused(type: SlayerTaskType?, id: Int, position: Position): String? {
        val player = InventoryProductionFixtures.bot()
        if (type != null) player.activeSlayerTask = ActiveSlayerTask(type, SlayerMaster.DURADEL, 10)
        return TaskOnlyAreas.failureMessage(player, npc(id, position))
    }

    @Test
    fun slieveKeepsTheBlackDragonsForTheirTask() {
        val dragon = Position(2785, 9823, 1)
        val young = Position(2858, 9828, 1)
        assertTrue(refused(null, BLACK_DRAGON, dragon)!!.startsWith("Slieve"))
        assertNotNull(refused(SlayerTaskType.BLUE_DRAGON, BABY_BLACK_DRAGON, young))
        assertNull(refused(SlayerTaskType.BLACK_DRAGON, BLACK_DRAGON, dragon))
        assertNull(refused(SlayerTaskType.BLACK_DRAGON, BABY_BLACK_DRAGON, young))
    }

    @Test
    fun eveKeepsTheBlueDragonsForTheirTask() {
        for (dragon in listOf(Position(2889, 9804, 1), Position(2955, 9821, 1))) {
            assertTrue(refused(null, BLUE_DRAGON, dragon)!!.startsWith("Eve"))
            assertNull(refused(SlayerTaskType.BLUE_DRAGON, BLUE_DRAGON, dragon))
        }
    }

    @Test
    fun theDragonsBelowAreOpenToAll() {
        assertNull(refused(null, BLACK_DRAGON, Position(2829, 9825)))
        assertNull(refused(null, BLUE_DRAGON, Position(2903, 9780)))
        assertNull(refused(null, BABY_BLUE_DRAGON, Position(2918, 9792)))
    }

    @Test
    fun theStairsLeadUpAndDownToOpenFloor() {
        val landings = mapOf(
            Position(2881, 9825) to Position(2880, 9825, 1), Position(2881, 9825, 1) to Position(2883, 9825),
            Position(2904, 9813) to Position(2903, 9813, 1), Position(2904, 9813, 1) to Position(2906, 9813))
        for ((stairs, landing) in landings) {
            val steps = mock(GameObject::class.java)
            `when`(steps.position).thenReturn(stairs)
            val known = KnownStairs.forStairs(steps)!!
            val climb = if (stairs.z == 0) known.up else known.down
            assertEquals(landing, climb!!.from(stairs))
            assertTrue(free(landing), "$landing")
        }
    }

    @Test
    fun theShortcutsStandOnTheMapWithOpenEnds() {
        for (shortcut in listOf(AgilityShortcut.TAVERLEY_ROCKS, AgilityShortcut.TAVERLEY_RAILING)) {
            assertTrue(shortcut.objects.all { (id, position) -> map.isPlaced(id, position) }, "$shortcut")
            assertTrue(shortcut.ends.all(::free), "$shortcut")
        }
    }
}
