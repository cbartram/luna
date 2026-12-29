package game.content.observatory

import api.combat.death.PlayerGraves.graveData
import com.google.gson.JsonParser
import io.luna.game.model.Position
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.attr.AttributeMap
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`

/**
 * Checks where characters go whose save holds a tile of the maze where the smoke devils are now.
 *
 * @author cbartram
 */
class ObservatoryMazeTest {

    private fun player(at: Position): Pair<Player, () -> Position> {
        var position = at
        val plr = mock(Player::class.java)
        `when`(plr.attributes()).thenReturn(AttributeMap())
        `when`(plr.position).thenAnswer { position }
        doAnswer { position = it.getArgument(0); null }.`when`(plr).move(any(Position::class.java))
        return plr to { position }
    }

    @Test
    fun aTileOfTheOldMazeLiesOneSquareSouthWestNow() {
        assertEquals(Position(2304, 9344), ObservatoryMaze.movedFrom(Position(2368, 9408)))
        assertEquals(Position(2367, 9407), ObservatoryMaze.movedFrom(Position(2431, 9471)))
        for (other in listOf(Position(2367, 9408), Position(2432, 9471), Position(2400, 9407), Position(2411, 3061))) {
            assertNull(ObservatoryMaze.movedFrom(other))
        }
    }

    @Test
    fun theTilesBehindTheNewStairsLeadToTheirFoot() {
        for (x in 2419..2420) {
            assertEquals(Position(2356, 9396), ObservatoryMaze.movedFrom(Position(x, 9462)))
        }
    }

    @Test
    fun aCharacterMovesAtTheFirstLoginOnly() {
        val (plr, position) = player(Position(2420, 9459))
        ObservatoryMaze.follow(plr)
        assertEquals(Position(2356, 9395), position())

        // Later the character walks into the Smoke Devil Dungeon and logs out there.
        plr.move(Position(2404, 9416))
        ObservatoryMaze.follow(plr)
        assertEquals(Position(2404, 9416), position())
    }

    @Test
    fun aCharacterFromElsewhereStaysAndIsNeverMovedLater() {
        val (plr, position) = player(Position(3222, 3218))
        ObservatoryMaze.follow(plr)
        verify(plr, never()).move(any(Position::class.java))
        plr.move(Position(2404, 9416))
        ObservatoryMaze.follow(plr)
        assertEquals(Position(2404, 9416), position())
    }

    @Test
    fun aGraveInTheOldMazeMovesToo() {
        val (plr, _) = player(Position(3222, 3218))
        plr.graveData = JsonParser.parseString("""{"x":2391,"y":9458,"z":0,"ticks":100,"items":[]}""").asJsonObject
        ObservatoryMaze.follow(plr)
        val grave = plr.graveData!!
        assertEquals(2327, grave["x"].asInt)
        assertEquals(9394, grave["y"].asInt)
        assertEquals(100, grave["ticks"].asInt)
    }
}
