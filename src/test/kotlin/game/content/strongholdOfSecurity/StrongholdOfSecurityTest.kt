package game.content.strongholdOfSecurity

import api.bot.script.InventoryProductionFixtures
import api.bot.webwalk.TestCache
import engine.spawn.NewerMap
import game.obj.crossings.ImportedObjects
import io.luna.game.model.Direction
import io.luna.game.model.Position
import io.luna.game.model.item.Item
import io.luna.game.model.mob.bot.Bot
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`
import org.mockito.Mockito.verify

/**
 * The doors, portals and rewards of the Stronghold of Security.
 *
 * @author cbartram
 */
class StrongholdOfSecurityTest {

    companion object {
        private const val COINS = 995

        @JvmStatic
        @BeforeAll
        fun load() = InventoryProductionFixtures.initialize()
    }

    private val map by lazy {
        TestCache.require377()
        NewerMap(setOf(29 to 81, 31 to 81, 33 to 82, 36 to 81))
    }

    private fun doors() = StrongholdFloor.entries.flatMap { it.doors }.map { ImportedObjects.number(it) }.toSet()

    @Test
    fun everyDoorLeadsIntoTheSpaceBetweenTwoRoomsFromOneSideOnly() {
        val objects = map.placedObjects.groupBy { it.position }
        val doors = map.placedObjects.filter { it.id in doors() }
        assertEquals(280, doors.size)
        for (door in doors) {
            val on = door.position
            val step = listOf(Direction.WEST, Direction.NORTH, Direction.EAST, Direction.SOUTH)[door.direction.id]
            val other = on.translate(1, step)
            val (there, betweenOnIt) = StrongholdOfSecurity.passage(door, on) { objects[it].orEmpty() }
            val (back, betweenBeyond) = StrongholdOfSecurity.passage(door, other) { objects[it].orEmpty() }
            assertEquals(other, there, "$on")
            assertEquals(on, back, "$other")
            assertTrue(betweenOnIt != betweenBeyond, "$on has a partner on neither side or both")
        }
    }

    private fun player(combat: Int = 3): Bot {
        val plr = InventoryProductionFixtures.bot()
        `when`(plr.combatLevel).thenReturn(combat)
        `when`(plr.position).thenReturn(Position(1906, 5222))
        return plr
    }

    @Test
    fun theCoinsOfAFloorAreClaimedOnce() {
        val plr = player()
        val floors = StrongholdFloor.entries.filter { it.coins > 0 }
        for (floor in floors + floors) {
            StrongholdOfSecurity.openChest(plr, floor)
        }
        assertEquals(10_000, plr.inventory.computeAmountForId(COINS))
        assertTrue(floors.all { StrongholdOfSecurity.claimed(plr, it) })
        assertFalse(StrongholdOfSecurity.claimed(plr, StrongholdFloor.SEPULCHRE_OF_DEATH))
    }

    @Test
    fun aFullInventoryKeepsTheRewardForLater() {
        val plr = player()
        repeat(28) { plr.inventory.add(Item(1925)) }
        StrongholdOfSecurity.openChest(plr, StrongholdFloor.VAULT_OF_WAR)
        assertFalse(StrongholdOfSecurity.claimed(plr, StrongholdFloor.VAULT_OF_WAR))
        assertEquals(0, plr.inventory.computeAmountForId(COINS))
    }

    @Test
    fun aPortalOpensForTheRewardOrTheCombatLevel() {
        val floor = StrongholdFloor.VAULT_OF_WAR
        val weak = player(25)
        StrongholdOfSecurity.usePortal(weak, floor)
        verify(weak, org.mockito.Mockito.never()).move(floor.treasureRoom)
        val strong = player(26)
        StrongholdOfSecurity.usePortal(strong, floor)
        verify(strong).move(floor.treasureRoom)
        StrongholdOfSecurity.openChest(weak, floor)
        StrongholdOfSecurity.usePortal(weak, floor)
        verify(weak).move(floor.treasureRoom)
        val veteran = player(126)
        StrongholdOfSecurity.usePortal(veteran, StrongholdFloor.SEPULCHRE_OF_DEATH)
        verify(veteran, org.mockito.Mockito.never()).move(StrongholdFloor.SEPULCHRE_OF_DEATH.treasureRoom)
    }
}
