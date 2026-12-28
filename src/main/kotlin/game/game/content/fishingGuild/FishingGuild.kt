package game.content.fishingGuild

import api.predef.ext.*
import game.obj.doors.DoorPassageAction
import game.obj.doors.DoorType
import io.luna.game.model.area.SimpleBoxArea
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.Skill
import io.luna.game.model.`object`.GameObject

/**
 * Fishing Guild admission through its native door, and the hidden Fishing boost inside. Only entry checks the current
 * Fishing level for admission.
 *
 * @author lare96
 */
object FishingGuild {

    const val DOOR = 2025
    const val MASTER_FISHER = 308
    const val REQUIRED_LEVEL = 68

    /**
     * The Fishing levels that catch rolls gain inside the guild.
     */
    private const val HIDDEN_BOOST = 7

    /**
     * The guild grounds and docks, north of the door.
     */
    private val GROUNDS = SimpleBoxArea.of(2586, 3394, 2622, 3426)

    private val doorType = DoorType(DOOR, 1535, null, null, null, 3)

    /**
     * Whether the current Fishing level, including boosts and drains, permits entry.
     */
    fun canEnter(plr: Player): Boolean = plr.skill(Skill.FISHING).level >= REQUIRED_LEVEL

    /**
     * The Fishing level that the catch rolls of [plr] use: the current level, of which at most 99 counts. Inside the
     * guild it is 7 above that. The guild boost does not show and meets no requirement.
     */
    fun catchLevel(plr: Player): Int {
        val level = plr.skill(Skill.FISHING).level
        val visible = minOf(level, 99)
        return if (plr.position in GROUNDS) visible + HIDDEN_BOOST else visible
    }

    /**
     * Checks boosts and drains on entry, while allowing a drained player to leave.
     */
    internal fun checkAccess(plr: Player, entering: Boolean): Boolean {
        if (!entering || canEnter(plr)) {
            return true
        }
        plr.newDialogue().npc(MASTER_FISHER,
            "Hello, only the top fishers are allowed in here,",
            "you need a Fishing level of 68 to enter.").open()
        return false
    }

    /**
     * Aligns with the entrance and checks admission immediately before crossing.
     */
    fun openDoor(plr: Player, door: GameObject) {
        if (plr.actions.first(Crossing::class.java) == null) {
            plr.submitAction(Crossing(plr, door))
        }
    }

    /**
     * Uses a private passage so other players cannot follow through without their own level check.
     * The south-facing entrance is approached from the side opposite the door's own tile.
     *
     * @author lare96
     */
    private class Crossing(plr: Player, door: GameObject) : DoorPassageAction(plr, door, doorType) {
        override fun checkAccess(entering: Boolean): Boolean = FishingGuild.checkAccess(mob, !entering)
    }
}
