package game.obj.crossings

import game.obj.entrances.Entrances
import io.luna.game.model.Position
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.interact.InteractionPolicy
import io.luna.game.model.mob.interact.InteractionType

/**
 * Larry's boat between the Rellekka shore and the north shore of Weiss. It is free and open to everybody.
 *
 * TODO Once Making Friends with My Arm is added, only players who have started it may sail to Weiss.
 *
 * @author cbartram
 */
internal object WeissBoat {

    /**
     * The boat, which stands at both ends.
     */
    const val BOAT = 21177

    val RELLEKKA_LANDING = Position(2707, 3732)

    val WEISS_LANDING = Position(2849, 3967)

    /**
     * The boat off Weiss lies with its far end toward the shore, six tiles from the landing by its position.
     */
    val POLICY = InteractionPolicy(InteractionType.DISTANCE, 6)

    /**
     * Where the land of Weiss begins, going north.
     */
    private const val WEISS_SOUTH = 3900

    /**
     * Sails to the other end of the way that [plr] is on.
     */
    fun travel(plr: Player) =
        if (plr.position.y < WEISS_SOUTH) toWeiss(plr) else toRellekka(plr)

    fun toWeiss(plr: Player) = Entrances.travel(plr, WEISS_LANDING, "You board Larry's boat...", delay = 3,
                                                arrival = "...and land on the north shore of Weiss.")

    fun toRellekka(plr: Player) = Entrances.travel(plr, RELLEKKA_LANDING, "You board Larry's boat...", delay = 3,
                                                   arrival = "...and arrive back near Rellekka.")
}
