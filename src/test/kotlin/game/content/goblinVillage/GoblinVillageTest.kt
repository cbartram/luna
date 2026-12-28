package game.content.goblinVillage

import api.bot.webwalk.TestCache
import engine.obj.SpecialLadder
import engine.spawn.NewerMap
import game.skill.runecrafting.enterAltar.Altar
import io.luna.game.model.Direction
import io.luna.game.model.Position
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Checks that the house of Goblin Village is climbed to its second floor, that the ruins of the mind altar keep their
 * number, and that the places which scripts name in the village, at the Black Knights' Fortress and on Ice Mountain
 * can be walked to.
 *
 * @author cbartram
 */
class GoblinVillageTest {

    private val map by lazy {
        TestCache.require377()
        NewerMap(setOf(46 to 53, 46 to 54, 47 to 53, 47 to 54))
    }

    private fun reachable(start: Position): Set<Position> {
        val seen = hashSetOf(start)
        val queue = ArrayDeque(listOf(start))
        while (queue.isNotEmpty()) {
            val at = queue.removeFirst()
            for (direction in Direction.NESW) {
                val next = at.translate(1, direction)
                if (next.x in 2944..3071 && next.y in 3392..3519 && map.canStep(at, direction) && seen.add(next)) {
                    queue.add(next)
                }
            }
        }
        return seen
    }

    @Test
    fun theLadderOfTheHouseReachesItsSecondFloor() {
        val up = SpecialLadder.GOBLIN_VILLAGE_HOUSE_UP
        val down = SpecialLadder.GOBLIN_VILLAGE_HOUSE_DOWN
        assertTrue(down.destination in reachable(Position(2955, 3502))) { "The foot of the ladder is not reached." }
        val upstairs = reachable(up.destination)
        // The two goblins of the second floor.
        assertTrue(Position(2955, 3496, 2) in upstairs && Position(2958, 3497, 2) in upstairs) { upstairs.toString() }
    }

    @Test
    fun thePlacesThatScriptsNameAreReached() {
        val walkable = reachable(Position(2955, 3502))
        // The village, the goblin camp, the bears, the oracle, the mind altar, Ice Mountain and a clue.
        val tiles = listOf(Position(2957, 3507), Position(2955, 3499), Position(2967, 3480),
                           Position(2966, 3456), Position(3013, 3501), Position(2980, 3514),
                           Position(3025, 3462), Position(3005, 3475))
        assertEquals(emptyList<Position>(), tiles.filterNot { it in walkable })
    }

    @Test
    fun theRuinsOfTheMindAltarKeepTheirNumber() {
        assertTrue(map.isPlaced(Altar.MIND.outsideId, Position(2981, 3513))) { "The ruins cannot be entered." }
    }
}
