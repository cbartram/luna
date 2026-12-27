package game.content.partyRoom

import io.luna.game.model.Position
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * Checks where characters go whose saved tile is inside a rebuilt building.
 *
 * @author cbartram
 */
class RebuiltPlacesTest {

    @Test
    fun theUpperFloorOfTheOldPartyRoomLeadsOut() {
        assertEquals(RebuiltPlaces.SEERS_PATH, RebuiltPlaces.exitFrom(Position(2737, 3464, 1)) { true })
    }

    @Test
    fun aBlockedTileLeadsToTheStreet() {
        assertEquals(RebuiltPlaces.SEERS_PATH, RebuiltPlaces.exitFrom(Position(2735, 3470)) { false })
        assertEquals(RebuiltPlaces.FALADOR_STREET, RebuiltPlaces.exitFrom(Position(3045, 3378)) { false })
    }

    @Test
    fun aFreeTileAndOtherPlacesStay() {
        assertNull(RebuiltPlaces.exitFrom(Position(3045, 3374)) { true })
        assertNull(RebuiltPlaces.exitFrom(Position(2736, 3475)) { true })
        assertNull(RebuiltPlaces.exitFrom(Position(3200, 3200)) { false })
    }
}
