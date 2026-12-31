package game.item.consumable.potion

import game.player.item.consume.potion.PotionDecanting
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.varp.PersistentVarp

/**
 * The "Vial smash" setting: a potion leaves no empty vial behind after its last dose. The client draws its row on the
 * "Game" page of the settings panel and reads the choice from [PersistentVarp.VIAL_SMASH].
 *
 * @author cbartram
 */
object VialSmash {

    /**
     * The virtual button that switches the setting off.
     */
    const val OFF_BUTTON = 20070

    /**
     * The virtual button that switches the setting on.
     */
    const val ON_BUTTON = 20071

    /**
     * What stays in the inventory after [plr] drank the last dose of a potion: an empty vial, or `null` for nothing.
     */
    fun leftover(plr: Player): Item? =
        if (plr.varpManager.getValue(PersistentVarp.VIAL_SMASH) == 1) null else Item(PotionDecanting.EMPTY_VIAL)
}
