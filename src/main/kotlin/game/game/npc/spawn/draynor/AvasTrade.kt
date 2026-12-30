package game.npc.spawn.draynor

import api.predef.*
import game.player.Messages
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.combat.AvasDevice

/**
 * What Ava takes for the capes that bring ammunition back.
 *
 * @author cbartram
 */
object AvasTrade {
    const val COINS = 995
    const val STEEL_ARROW = 886

    /**
     * What Ava asks for either cape in coins.
     */
    const val PRICE = 999

    /**
     * The steel arrows that go into an accumulator.
     */
    const val ARROWS = 75

    /**
     * The Ranged level that it takes to buy and to wear [device].
     */
    fun level(device: AvasDevice): Int = when (device) {
        AvasDevice.ATTRACTOR -> 30
        AvasDevice.ACCUMULATOR -> 50
    }

    /**
     * Whether [plr] has the Ranged level for [device], without boosts.
     */
    fun mayBuy(plr: Player, device: AvasDevice): Boolean = plr.ranged.staticLevel >= level(device)

    /**
     * What [plr] pays for [device]. An attractor in the inventory takes the place of the coins for an accumulator.
     */
    fun cost(plr: Player, device: AvasDevice): List<Item> = when (device) {
        AvasDevice.ATTRACTOR -> listOf(Item(COINS, PRICE))
        AvasDevice.ACCUMULATOR -> listOf(Item(STEEL_ARROW, ARROWS),
            if (plr.inventory.contains(AvasDevice.ATTRACTOR.id)) Item(AvasDevice.ATTRACTOR.id) else Item(COINS, PRICE))
    }

    /**
     * Trades [cost] for [device]. Returns `false`, having taken nothing, if [plr] lacks the level, a part of the cost or
     * the room for it.
     */
    fun buy(plr: Player, device: AvasDevice, cost: List<Item>): Boolean {
        val inventory = plr.inventory
        if (!mayBuy(plr, device) || !cost.all { inventory.contains(it) }) return false
        val reward = Item(device.id)
        val leavesRoom = cost.any { !it.itemDef.isStackable || inventory.computeAmountForId(it.id) == it.amount }
        if (!leavesRoom && !inventory.hasSpaceFor(reward)) {
            plr.sendMessage(Messages.inventoryFull())
            return false
        }
        return inventory.updateAll(listOf(reward), cost)
    }
}
