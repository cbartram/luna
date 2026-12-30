package game.content.wildernessLairs

import io.luna.game.model.Position
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.PlayerRights

/**
 * The lairs of the Wilderness bosses and the Escape Caves between them. The bosses are not there, so every entrance
 * only lets staff through. Every way out is open.
 *
 * @author cbartram
 */
object WildernessLairs {

    /**
     * A way that using an object takes.
     *
     * @param id The number of the object on the newer map.
     * @param obj The south west tile of the object.
     * @param to Where it leads.
     */
    data class Way(val id: Int, val obj: Position, val to: Position)

    /** The answer of a closed entrance. */
    const val CLOSED = "The way is not open yet."

    /** Where the exits of the dens of the Escape Caves let out, one of them at random. */
    val ESCAPE_POINTS = listOf(Position(3346, 10290), Position(3374, 10290), Position(3347, 10251))

    /** The ways in from the surface. */
    val ENTRANCES = listOf(
        // Scorpia.
        Way(26762, Position(3231, 3936), Position(3233, 10332)),
        Way(26762, Position(3231, 3951), Position(3232, 10351)),
        Way(26762, Position(3241, 3949), Position(3243, 10351)),
        // Vet'ion, Callisto and Venenatis.
        Way(46995, Position(3221, 3787), Position(3295, 10193, 1)),
        Way(47140, Position(3291, 3849), Position(3359, 10317)),
        Way(47077, Position(3321, 3794), Position(3423, 10185, 2)),
        // Calvar'ion, Artio and Spindel.
        Way(46996, Position(3180, 3683), Position(1887, 11536, 1)),
        Way(47141, Position(3115, 3676), Position(1759, 11533)),
        Way(47078, Position(3183, 3744), Position(1631, 11529, 2)),
        // The Escape Caves.
        Way(47175, Position(3282, 3774), Position(3359, 10246)),
        Way(47175, Position(3260, 3832), Position(3338, 10287)),
        Way(47175, Position(3320, 3830), Position(3380, 10287)),
        Way(47175, Position(3284, 3807), Position(3360, 10273)),
        // The Corporeal Beast.
        Way(678, Position(3201, 3679), Position(2964, 4382, 2)))

    /** The ways out to the surface. */
    val EXITS = listOf(
        Way(26763, Position(3233, 10331), Position(3232, 3938)),
        Way(26763, Position(3232, 10352), Position(3233, 3950)),
        Way(26763, Position(3243, 10352), Position(3242, 3948)),
        Way(46925, Position(1886, 11534, 1), Position(3179, 3683)),
        Way(47122, Position(1758, 11531), Position(3116, 3675)),
        Way(47000, Position(1630, 11527, 2), Position(3184, 3743)),
        Way(47147, Position(3358, 10244), Position(3283, 3773)),
        Way(47148, Position(3336, 10287), Position(3261, 3831)),
        Way(47148, Position(3382, 10287), Position(3321, 3829)),
        Way(47149, Position(3361, 10273), Position(3285, 3806)),
        Way(679, Position(2963, 4382, 2), Position(3206, 3681)))

    /** The exits of the dens of Vet'ion, Callisto and Venenatis, which lead into the Escape Caves. */
    val DEN_EXITS = listOf(
        46925 to Position(3294, 10190, 1),
        47122 to Position(3358, 10315),
        47000 to Position(3422, 10183, 2))

    /** The passage in front of the Corporeal Beast. */
    const val PASSAGE = 677

    /** The two sides of the passage in front of the Corporeal Beast. */
    val PASSAGE_WEST = Position(2970, 4384, 2)
    val PASSAGE_EAST = Position(2974, 4384, 2)

    /**
     * Takes [plr] through the entrance [way], if the player is staff.
     */
    fun enter(plr: Player, way: Way) {
        if (plr.rights >= PlayerRights.MODERATOR) {
            plr.move(way.to)
        } else {
            plr.sendMessage(CLOSED)
        }
    }

    /**
     * @return Where the passage takes [plr], which is the other side.
     */
    fun throughPassage(plr: Player) = if (plr.position.x < PASSAGE_EAST.x - 1) PASSAGE_EAST else PASSAGE_WEST
}
