package game.item.teleport

import api.predef.*
import game.player.Sound
import game.skill.magic.Magic.findLandingTile
import game.content.revenantCaves.CaveTeleport.Companion.submitTeleport
import game.skill.magic.teleportSpells.TeleportAction
import game.skill.magic.teleportSpells.TeleportAction.Companion.teleportDelay
import game.skill.magic.teleportSpells.TeleportSequence
import game.skill.magic.teleportSpells.TeleportSpell
import io.luna.game.model.LocalSound
import io.luna.game.model.chunk.ChunkUpdatableView
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.block.Animation
import io.luna.game.model.mob.block.Graphic
import io.luna.util.parser.impl.ImportedNpcs

/**
 * Breaking a teleport tablet: the player snaps it, sinks into it and lands three ticks after the break, where the
 * tablet's spell leads.
 *
 * @author cbartram
 */
object TeleportTabletBreak : TeleportSequence {

    /**
     * The player snapping the tablet, by its Old School number.
     */
    private const val BREAK_ANIMATION = 4069

    /**
     * The player sinking into the broken tablet, by its Old School number.
     */
    private const val SINK_ANIMATION = 4071

    /**
     * The broken tablet taking the player, by its Old School number.
     */
    private const val SINK_GRAPHIC = 678

    /**
     * Breaks the [tablet] in inventory slot [index]. A tablet needs no Magic level and no runes, but everything that
     * blocks a teleport spell blocks it too. One tablet is used, and only once the teleport starts.
     */
    fun breakTablet(plr: Player, index: Int, tablet: TeleportTablet) {
        if (!plr.teleportDelay.ready(2) || !tablet.mayUse(plr)) {
            return
        }
        val landing = findLandingTile(tablet.spell.destination, TeleportSpell.LANDING_RADIUS)
        plr.submitTeleport(object : TeleportAction(plr, destination = landing, style = TeleportTabletBreak) {
            override fun beforeLock(): Boolean = plr.inventory[index]?.id == tablet.id && super.beforeLock()

            override fun onTeleport() {
                plr.inventory.remove(index, Item(tablet.id))
            }
        })
    }

    override fun step(action: TeleportAction): Boolean {
        val plr = action.mob
        return when (action.executions) {
            0 -> {
                LocalSound.of(ctx, Sound.TELEPORT_ALL, plr.position, ChunkUpdatableView.globalView()).display()
                plr.animation(Animation(ImportedNpcs.animation(BREAK_ANIMATION)))
                true
            }

            1 -> {
                plr.animation(Animation(ImportedNpcs.animation(SINK_ANIMATION)))
                plr.graphic(Graphic(ImportedNpcs.graphic(SINK_GRAPHIC)))
                true
            }

            2 -> true
            3 -> {
                // The sinking holds its last frame until it is cancelled.
                action.land()
                plr.animation(Animation.CANCEL)
                false
            }

            else -> false
        }
    }
}
