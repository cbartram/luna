package game.player.command

import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player

/**
 * Sets of gear and supplies for player killing, given to staff by command.
 *
 * @property items The gear, ammunition, runes and potions of the kit. Each entry takes one inventory slot.
 * @author cbartram
 */
enum class PkKit(val items: List<Item>) {

    /**
     * Karil's armour and a magic shortbow.
     */
    RANGED(listOf(
        Item(4732), // Karils coif
        Item(4736), // Karils leathertop
        Item(4738), // Karils leatherskirt
        Item(6585), // Amulet of fury
        Item(6568), // Obsidian cape
        Item(861), // Magic shortbow
        Item(2491), // Black d'hide vamb
        Item(2577), // Ranger boots
        Item(6733), // Archers ring
        Item(892, 500), // Rune arrow
        Item(2444), Item(2444), // Ranging potion(4)
        Item(3024), Item(3024), Item(3024), Item(3024) // Super restore(4)
    )),

    /**
     * Ahrim's robes, a master wand that autocasts ancient magicks, and runes for 500 casts of Ice Barrage.
     */
    MAGIC(listOf(
        Item(4708), // Ahrims hood
        Item(4712), // Ahrims robetop
        Item(4714), // Ahrims robeskirt
        Item(6585), // Amulet of fury
        Item(2412), // Saradomin cape
        Item(6914), // Master wand
        Item(6889), // Mage's book
        Item(6922), // Infinity gloves
        Item(6920), // Infinity boots
        Item(6731), // Seers ring
        Item(555, 3000), // Water rune
        Item(560, 2000), // Death rune
        Item(565, 1000), // Blood rune
        Item(3040), Item(3040), // Magic potion(4)
        Item(3024), Item(3024), Item(3024), Item(3024) // Super restore(4)
    ));

    /**
     * Adds this kit to the inventory of [plr] and fills the slots that are left with sharks. Nothing is added when the
     * kit does not fit.
     *
     * @return `true` if the kit was added.
     */
    fun give(plr: Player): Boolean {
        val inventory = plr.inventory
        if (!inventory.hasSpaceForAll(items)) {
            return false
        }
        inventory.addAll(items)
        val free = inventory.computeRemainingSize()
        if (free > 0) {
            inventory.add(Item(SHARK, free))
        }
        return true
    }

    companion object {

        /**
         * The food that fills up a kit.
         */
        const val SHARK = 385
    }
}
