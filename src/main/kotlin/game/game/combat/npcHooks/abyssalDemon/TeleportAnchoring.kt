package game.combat.npcHooks.abyssalDemon

import api.attr.Attr
import api.attr.getValue
import api.attr.setValue
import api.predef.*
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player

/**
 * The Teleport anchoring scroll, which stops the teleport attacks of abyssal demons on its reader for good.
 *
 * @author cbartram
 */
object TeleportAnchoring {

    /**
     * The scroll identifier.
     */
    const val SCROLL = 8053

    /**
     * Whether the player has read a scroll.
     */
    var Player.teleportAnchored by Attr.boolean().persist("teleport_anchored")

    /**
     * Uses up the scroll in [slot], unless [plr] has read one before.
     */
    fun read(plr: Player, slot: Int) {
        if (plr.teleportAnchored) {
            plr.sendMessage("You already know what this scroll has to teach.")
            return
        }
        if (plr.inventory.remove(slot, Item(SCROLL))) {
            plr.teleportAnchored = true
            plr.sendMessage("You read the scroll. Abyssal demons can no longer teleport you.")
        }
    }
}
