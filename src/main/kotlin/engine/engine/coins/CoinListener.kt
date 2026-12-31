package engine.coins

import io.luna.game.model.item.Item
import io.luna.game.model.item.ItemContainer
import io.luna.game.model.item.ItemContainerListener
import io.luna.game.model.mob.Player

/**
 * Tells the [CoinLedger] about the coins in a container of a player. A container that is loaded reports nothing, since
 * its coins existed before.
 *
 * @author cbartram
 */
class CoinListener(private val player: Player) : ItemContainerListener {

    override fun onSingleUpdate(index: Int, items: ItemContainer, oldItem: Item?, newItem: Item?) {
        CoinLedger.live.changed(player, oldItem, newItem)
    }

    override fun onBulkUpdate(index: Int, items: ItemContainer, oldItem: Item?, newItem: Item?) {
        CoinLedger.live.changed(player, oldItem, newItem)
    }
}
