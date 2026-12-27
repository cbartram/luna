package game.obj.crossings

import api.attr.Attr
import api.attr.getValue
import api.attr.setValue
import api.bot.isRealBot
import api.predef.*
import api.predef.ext.*
import game.skill.agility.AgilityAction
import game.skill.agility.AgilityApproach
import game.skill.agility.AgilityStep
import game.skill.agility.shortcut.ShortcutMoves
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.interact.InteractionPolicy
import io.luna.game.model.`object`.GameObject
import io.luna.util.parser.impl.ImportedNpcs

/**
 * The jump over the Wilderness Ditch. Neither a fight nor a Tele Block stops it. On the way towards the Wilderness a
 * warning comes first, which a player can turn off for good.
 *
 * @author cbartram
 */
internal object DitchJump {

    /**
     * The Old School numbers of the pieces of the ditch.
     */
    private val OBJECTS = listOf(23271, 50652)

    /**
     * The Old School number of the jump.
     */
    private const val ANIMATION = 6132

    /**
     * Whether a player has turned the warning off.
     */
    var Player.ditchWarningOff by Attr.boolean().persist("wilderness_ditch_warning_off")

    /**
     * The numbers in the cache of the pieces of the ditch.
     */
    val ids: Set<Int> by lazy { OBJECTS.map(ImportedObjects::number).toSet() }

    /**
     * Where a player on [position] jumps from and lands, over the piece [obj]. A piece lies across the ditch, two tiles
     * long.
     */
    fun ends(obj: GameObject, position: Position): Pair<Position, Position> {
        val at = obj.position
        val northSouth = obj.direction.id % 2 == 0
        val low = if (northSouth) at.translate(0, -1) else at.translate(-1, 0)
        val high = if (northSouth) at.translate(0, 2) else at.translate(2, 0)
        val onLow = if (northSouth) position.y <= at.y else position.x <= at.x
        return if (onLow) low to high else high to low
    }

    /**
     * Whether the jump from [from] to [to] is towards the Wilderness, which lies north of the long ditch and west of the
     * short piece.
     */
    fun entering(from: Position, to: Position): Boolean = to.y > from.y || to.x < from.x

    /**
     * Jumps [plr] over the piece [obj], after walking them to the tile in front of it.
     */
    fun use(plr: Player, obj: GameObject) {
        if (!ShortcutMoves.ready(plr) || obj.state != EntityState.ACTIVE) {
            return
        }
        val (from, to) = ends(obj, plr.position)
        if (plr.world.collisionManager.isBlocked(to, false)) {
            plr.sendMessage("Something is in the way on the other side.")
            return
        }
        val begin = {
            if (at(plr, obj, from)) {
                if (!entering(from, to) || plr.isRealBot() || plr.ditchWarningOff) {
                    jump(plr, to)
                } else {
                    warn(plr, obj, from, to)
                }
            }
        }
        if (plr.position == from) begin() else plr.submitAction(AgilityApproach(plr, from) { begin() })
    }

    private fun at(plr: Player, obj: GameObject, from: Position) =
        ShortcutMoves.ready(plr) && plr.position == from && obj.state == EntityState.ACTIVE

    private fun warn(plr: Player, obj: GameObject, from: Position, to: Position) {
        val cross = { player: Player, silence: Boolean ->
            player.overlays.closeWindows()
            if (at(player, obj, from)) {
                if (silence) {
                    player.ditchWarningOff = true
                }
                jump(player, to)
            }
        }
        plr.newDialogue()
            .text("Warning! Beyond the ditch lies the Wilderness. Other players",
                  "can attack you there, and you can lose what you carry.")
            .options("Jump over.", { cross(it, false) },
                     "Jump over, and don't warn me again.", { cross(it, true) },
                     "Stay here.", { it.overlays.closeWindows() })
            .open()
    }

    private fun jump(plr: Player, to: Position) {
        val leap = AgilityStep(to, 2, animation = ImportedNpcs.animation(ANIMATION), moveStart = 30, moveEnd = 60)
        plr.submitAction(AgilityAction(plr, listOf(leap), null, valid = { ShortcutMoves.active(plr) }))
    }

    /**
     * The policy of a click on the ditch.
     */
    val POLICY: InteractionPolicy = InteractionPolicy.STANDARD_SIZE
}
