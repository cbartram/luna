package game.skill.magic.teleportSpells

import api.predef.*
import game.player.Sound
import io.luna.game.action.Action
import io.luna.game.action.ActionState
import io.luna.game.action.ActionType
import io.luna.game.model.EntityState
import io.luna.game.model.LocalSound
import io.luna.game.model.chunk.ChunkUpdatableView
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.block.Animation
import io.luna.game.model.mob.block.Graphic
import io.luna.util.parser.impl.ImportedNpcs

/**
 * The long cast of [HomeTeleport], as in the Old School game. The caster draws a circle of chalk around themselves, sits
 * down inside it and reads from a book until they fade away. The [teleport] then takes them to the other side.
 *
 * It ends without a teleport as soon as the caster is attacked, moves, or does anything else that ends a
 * [ActionType.WEAK] action, such as eating, using an object or opening a window. The caster is not locked, so they can
 * always give it up.
 *
 * @param plr The caster, who stands still.
 * @param teleport The teleport to start at the end, which checks once more whether it is allowed.
 * @author cbartram
 */
class HomeTeleportRitual(plr: Player, private val teleport: TeleportAction) :
    Action<Player>(plr, ActionType.WEAK, true, 1) {

    /**
     * A part of the ritual, by the numbers of the Old School game.
     */
    private class Stage(animation: Int, val sound: Sound? = null, graphic: Int? = null) {
        val animation = Animation(ImportedNpcs.animation(animation))
        val graphic = graphic?.let { Graphic(ImportedNpcs.graphic(it)) }
    }

    companion object {

        /**
         * How long it takes from the click until the caster lands, which is 14.4 seconds.
         */
        const val CAST_TICKS = 24

        /**
         * The stages by the tick that each starts on. They are as long as their animations need, within [CAST_TICKS].
         */
        private val STAGES = mapOf(
            0 to Stage(4847, Sound.AIDE_TELEPORT_CHALK, 800),
            7 to Stage(4850, Sound.AIDE_TELEPORT_SITDOWN),
            11 to Stage(4853, Sound.AIDE_TELEPORT_BOOK, 802),
            15 to Stage(4855, graphic = 803),
            21 to Stage(4857, Sound.AIDE_TELEPORT_PORTAL, 804))
    }

    /**
     * Where the caster drew the circle.
     */
    private val circle = plr.position

    override fun run(): Boolean {
        if (mob.combat.inCombat() || mob.position != circle) {
            interrupt()
            return false
        }
        // The caster lands on the tick after the teleport started.
        if (executions >= CAST_TICKS - 1) {
            mob.submitAction(teleport)
            if (teleport.isFinished) {
                standUp()
            }
            return true
        }
        STAGES[executions]?.let(::show)
        return false
    }

    /**
     * Shows the start of [stage], which players nearby hear too.
     */
    private fun show(stage: Stage) {
        mob.animation(stage.animation)
        stage.graphic?.let(mob::graphic)
        stage.sound?.let { LocalSound.of(ctx, it, circle, ChunkUpdatableView.globalView()).display() }
    }

    /**
     * Ends what the ritual shows.
     */
    private fun standUp() {
        mob.animation(Animation.CANCEL)
        mob.graphic(Graphic.NULL)
    }

    override fun onFinished() {
        if (state == ActionState.INTERRUPTED && mob.state == EntityState.ACTIVE && mob.isAlive) {
            standUp()
            mob.sendMessage("Your Home Teleport was interrupted.")
        }
    }
}
