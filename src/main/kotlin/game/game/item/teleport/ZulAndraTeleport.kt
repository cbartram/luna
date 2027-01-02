package game.item.teleport

import api.predef.*
import api.predef.ext.*
import game.content.revenantCaves.CaveTeleport.Companion.submitTeleport
import game.player.Sound
import game.skill.magic.Magic.findLandingTile
import game.skill.magic.teleportSpells.TeleportAction
import game.skill.magic.teleportSpells.TeleportAction.Companion.teleportDelay
import game.skill.magic.teleportSpells.TeleportSequence
import io.luna.game.model.LocalSound
import io.luna.game.model.Position
import io.luna.game.model.chunk.ChunkUpdatableView
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.block.Animation
import io.luna.game.model.mob.block.Graphic
import io.luna.util.parser.impl.ImportedNpcs

/**
 * The scroll that teleports to Zul-Andra, as an item and as the one that a dead Zulrah leaves on her shrine.
 *
 * @author cbartram
 */
object ZulAndraTeleport : TeleportSequence {

    /**
     * The scroll that players carry.
     */
    const val SCROLL = 8283

    /**
     * The middle of the landing, on the boards of Zul-Andra.
     */
    val LANDING = Position(2200, 3056)

    private const val LANDING_RADIUS = 1
    private const val READ_ANIMATION = 3864
    private const val READ_GRAPHIC = 1039

    /**
     * Teleports [plr] with the scroll in slot [index] of the inventory. It is used up once the teleport starts.
     */
    fun use(plr: Player, index: Int) {
        if (!plr.teleportDelay.ready(2)) return
        plr.submitTeleport(object : TeleportAction(plr, destination = landing(), style = ZulAndraTeleport) {
            override fun beforeLock(): Boolean = plr.inventory[index]?.id == SCROLL && super.beforeLock()

            override fun onTeleport() {
                plr.inventory.remove(index, Item(SCROLL))
            }
        })
    }

    /**
     * Teleports [plr] with a scroll that lies on the ground and stays there.
     */
    fun read(plr: Player) {
        if (!plr.teleportDelay.ready(2)) return
        plr.submitTeleport(TeleportAction(plr, destination = landing(), style = ZulAndraTeleport))
    }

    private fun landing() = findLandingTile(LANDING, LANDING_RADIUS)

    override fun step(action: TeleportAction): Boolean {
        val plr = action.mob
        return when (action.executions) {
            0 -> {
                LocalSound.of(ctx, Sound.TELEPORT_ALL, plr.position, ChunkUpdatableView.globalView()).display()
                plr.animation(Animation(ImportedNpcs.animation(READ_ANIMATION)))
                plr.graphic(Graphic(ImportedNpcs.graphic(READ_GRAPHIC)))
                true
            }
            1, 2 -> true
            3 -> {
                action.land()
                plr.animation(Animation.CANCEL)
                false
            }
            else -> false
        }
    }
}
