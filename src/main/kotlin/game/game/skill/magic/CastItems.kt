package game.skill.magic

import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player

/**
 * The items that casting a spell takes out of the inventory, with the nature runes that it takes out of the staff.
 *
 * @property staffRunes How many nature runes come out of a charged [BryophytasStaff].
 * @author cbartram
 */
class CastItems(private val items: List<Item>, private val staffRunes: Int = 0) : List<Item> by items {

    /**
     * These items together with [item].
     */
    fun with(item: Item): CastItems = CastItems(items + item, staffRunes)

    /**
     * Takes the nature runes out of the staff of [plr]. Each spell that needs nature runes calls this once it is cast,
     * beside removing the items.
     */
    fun useStaff(plr: Player) {
        if (staffRunes > 0) BryophytasStaff.use(plr, staffRunes)
    }
}
