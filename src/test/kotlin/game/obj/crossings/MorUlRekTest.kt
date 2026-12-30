package game.obj.crossings

import api.bot.webwalk.TestCache
import api.bot.script.InventoryProductionFixtures
import io.luna.game.model.item.Item
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Checks the hot vent doors into the inner city of Mor Ul Rek.
 *
 * @author cbartram
 */
class MorUlRekTest {

    private val doors = AreaCrossing.HOT_VENT_DOORS

    @Test
    fun everyDoorStandsBetweenTheEndsOfItsLane() {
        TestCache.require377()
        assertEquals(5, doors.lanes.size)
        for (lane in doors.lanes) {
            assertEquals(2, lane.outside.computeLongestDistance(lane.inside))
        }
    }

    @Test
    fun aFireCapeOpensTheWayInAndLeavingIsFree() {
        assertTrue(doors.rule.allows(InventoryProductionFixtures.bot(), false))
        val player = InventoryProductionFixtures.bot()
        player.inventory.add(Item(6570))
        assertTrue(doors.rule.admit(player, false))
    }
}
