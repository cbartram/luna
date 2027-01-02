package api.item.charge

import api.attr.Attr
import io.luna.game.model.def.ChargedWeaponDefinition
import io.luna.game.model.item.DynamicItem
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import java.util.concurrent.ThreadLocalRandom

/**
 * The result of [ChargedWeapons.load].
 *
 * @property weapon The weapon to put where the old one was. It is the old item when nothing went in.
 * @property loaded How many items went in.
 * @author cbartram
 */
data class LoadResult(val weapon: Item, val loaded: Int)

/**
 * The result of [ChargedWeapons.unload].
 *
 * @property weapon The empty weapon.
 * @property items The items that were inside.
 * @author cbartram
 */
data class UnloadResult(val weapon: Item, val items: List<Item>)

/**
 * Loads, uses and empties weapons that hold items.
 *
 * An empty weapon is a plain [Item] and a charged one is a [DynamicItem] that carries [WeaponCharges]. [load] and
 * [unload] never change the item they are given. They return another item with its own attributes, which the caller
 * puts into the slot of the old one, so that a save being written never holds the same items twice.
 *
 * @author cbartram
 */
object ChargedWeapons {

    /**
     * What a player reads when a charged weapon is refused.
     */
    const val UNCHARGE_FIRST = "You need to uncharge that first."

    private val CHARGES = Attr.obj { WeaponCharges() }.persist("weapon_charges")

    /**
     * Whether anything is inside [item]. This goes by what is stored on the item and not by the definitions.
     */
    @JvmStatic
    fun isCharged(item: Item?): Boolean = read(item)?.amounts?.any { it > 0 } == true

    /**
     * Whether a place that refuses the charged weapon [item] would take it once it is uncharged. [accepts] is the
     * check of that place, which is given the empty weapon. The empty id is the one stored on the item, so that this
     * works without a definition. It is `false` for an item that holds nothing.
     */
    @JvmStatic
    @JvmOverloads
    fun unchargingHelps(item: Item?, accepts: (Item) -> Boolean = { it.itemDef.isTradeable }): Boolean {
        val charges = read(item) ?: return false
        return isCharged(item) && accepts(Item(charges.emptyId))
    }

    /**
     * The items inside [item], or an empty list. This goes by what is stored on the item and not by the definitions.
     */
    @JvmStatic
    fun contents(item: Item?): List<Item> {
        val charges = read(item) ?: return emptyList()
        return charges.ids.indices
            .filter { charges.amounts[it] > 0 }
            .map { Item(charges.ids[it], charges.amounts[it]) }
    }

    /**
     * How many attacks the contents of [item] last: the lowest number that any hold allows. It is 0 for an item
     * without a definition.
     */
    @JvmStatic
    fun chargesLeft(item: Item?): Int {
        if (item == null) return 0
        val definition = definition(item) ?: return 0
        val contents = contents(item)
        return definition.holds().minOf { hold ->
            (contents.filter { it.id in hold.items() }.sumOf { it.amount } - hold.activation()).coerceAtLeast(0) / hold.perUse()
        }
    }

    /**
     * Puts up to [amount] of the item [id] into [item]. Nothing goes in when [item] has no definition, when no hold
     * accepts [id], or when the hold is full or has another kind of item. The caller takes the loaded items away.
     */
    @JvmStatic
    fun load(item: Item, id: Int, amount: Int): LoadResult {
        val nothing = LoadResult(item, 0)
        val definition = definition(item) ?: return nothing
        val hold = definition.holdFor(id).orElse(null) ?: return nothing
        if (amount <= 0 || item.amount != 1) return nothing

        val contents = contents(item)
        val held = contents.filter { it.id in hold.items() }
        if (held.any { it.id != id }) return nothing
        val loaded = minOf(amount, hold.capacity() - held.sumOf { it.amount })
        if (loaded <= 0 || held.sumOf { it.amount } + loaded < hold.activation()) return nothing

        val amounts = LinkedHashMap<Int, Int>()
        contents.forEach { amounts.merge(it.id, it.amount, Int::plus) }
        amounts.merge(id, loaded, Int::plus)

        val weapon = DynamicItem(definition.chargedId())
        weapon.attributes()[CHARGES] = WeaponCharges(
            definition.emptyId(), amounts.keys.toIntArray(), amounts.values.toIntArray()
        )
        return LoadResult(weapon, loaded)
    }

    /**
     * Takes everything out of [item]. An item that carries no [WeaponCharges] comes back as it is, with no items.
     */
    @JvmStatic
    fun unload(item: Item): UnloadResult {
        val charges = read(item) ?: return UnloadResult(item, emptyList())
        val emptyId = definition(item)?.emptyId() ?: charges.emptyId
        return UnloadResult(Item(emptyId), contents(item))
    }

    /**
     * Takes one use from what [player] wears in [slot], which is the weapon unless another one is named. The use that
     * takes the last item puts the plain empty item into the slot.
     *
     * @param roll Returns a number from 0 (inclusive) to 1 (exclusive) for each hold, which decides its use chance.
     * @return The items that were used up, without those that the use chance saved, or `null` if the weapon is not a
     * charged weapon with a definition or if a hold has too little. Nothing is taken then.
     */
    @JvmStatic
    @JvmOverloads
    fun use(player: Player, slot: Int = Equipment.WEAPON,
            roll: () -> Double = { ThreadLocalRandom.current().nextDouble() }): List<Item>? {
        val item = player.equipment[slot] ?: return null
        val definition = definition(item) ?: return null
        val charges = read(item) ?: return null

        val used = definition.holds().map { hold ->
            val index = charges.ids.indices.firstOrNull {
                charges.ids[it] in hold.items() && charges.amounts[it] - hold.activation() >= hold.perUse()
            } ?: return null
            hold to index
        }

        val amounts = charges.amounts.copyOf()
        val taken = ArrayList<Item>()
        for ((hold, index) in used) {
            if (roll() < hold.useChance()) {
                amounts[index] -= hold.perUse()
                taken += Item(charges.ids[index], hold.perUse())
            }
        }
        store(player, slot, definition, charges, amounts)
        return taken
    }

    /**
     * Takes up to [amount] of the item [id] out of the weapon that [player] wields, for weapons that hand out what they
     * hold and not one use for each attack. Taking the last item puts the plain empty weapon into the slot.
     *
     * @return How many items were taken.
     */
    @JvmStatic
    fun take(player: Player, id: Int, amount: Int): Int {
        val item = player.equipment[Equipment.WEAPON] ?: return 0
        val definition = definition(item) ?: return 0
        val charges = read(item) ?: return 0
        val index = charges.ids.indexOf(id)
        if (index == -1 || amount <= 0) return 0

        val amounts = charges.amounts.copyOf()
        val taken = minOf(amount, amounts[index])
        amounts[index] -= taken
        store(player, Equipment.WEAPON, definition, charges, amounts)
        return taken
    }

    /**
     * Puts the [amounts] that are left into the weapon in [slot]. An empty weapon takes its place when nothing is left,
     * and the old item keeps its contents then, so a save that already holds it stays consistent.
     */
    private fun store(player: Player, slot: Int, definition: ChargedWeaponDefinition, charges: WeaponCharges,
                      amounts: IntArray) {
        if (amounts.all { it == 0 }) {
            player.equipment[slot] = Item(definition.emptyId())
        } else {
            amounts.copyInto(charges.amounts)
        }
    }

    private fun definition(item: Item): ChargedWeaponDefinition? = ChargedWeaponDefinition.get(item.id).orElse(null)

    private fun read(item: Item?): WeaponCharges? =
        if (item is DynamicItem && item.attributes().has(CHARGES)) item.attributes()[CHARGES] else null
}
