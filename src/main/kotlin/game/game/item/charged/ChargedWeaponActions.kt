package game.item.charged

import api.item.charge.ChargedWeapons
import api.predef.*
import io.luna.game.model.def.ChargedWeaponDefinition
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.item.DynamicItem
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.overlay.NumberInput
import io.luna.util.StringUtils

/**
 * What a player does with a weapon that holds items: put items in, look at what is inside, and take it all out.
 *
 * A weapon is found again by reference when a question about it is answered, because the player can move, bank or
 * drop it while the question is open.
 *
 * @author cbartram
 */
object ChargedWeaponActions {

    private const val CHECK = "Check"

    /**
     * Registers the item handlers of every weapon in [definitions]. "Uncharge" in slot 5 of the item menu arrives as a
     * drop, which [drop] handles.
     */
    fun register(definitions: Iterable<ChargedWeaponDefinition>) {
        for (definition in definitions) {
            val weaponIds = setOf(definition.emptyId(), definition.chargedId())
            for (weaponId in weaponIds) {
                for (itemId in definition.holds().flatMap { it.items() }.toSet()) {
                    useItem(itemId).onItem(weaponId) {
                        val used = usedItemId == weaponId
                        charge(plr, if (used) usedItemIndex else targetItemIndex,
                               if (used) targetItemIndex else usedItemIndex)
                    }
                }
                definition.checkOption().ifPresent { if (!hasOther(optionsOf(weaponId), it, CHECK)) onOption(it, weaponId, ::check) }
                definition.unchargeOption().ifPresent { onOption(it, weaponId, ::askUncharge) }
            }
        }
    }

    /**
     * Handles a drop of the item at [index]. A charged weapon is never dropped: the player is asked to uncharge it.
     *
     * @return `false` if the item holds nothing, so that it is dropped like any other item.
     */
    fun drop(plr: Player, index: Int): Boolean {
        if (!ChargedWeapons.isCharged(plr.inventory[index])) return false
        askUncharge(plr, index)
        return true
    }

    /**
     * Puts the items at [itemIndex] into the weapon at [weaponIndex]. It asks for the amount when the player has more
     * than one of them. A weapon whose attacks take something from several holds asks for a number of charges instead, and
     * takes the items of all holds.
     */
    fun charge(plr: Player, weaponIndex: Int, itemIndex: Int) {
        val weapon = plr.inventory[weaponIndex] ?: return
        val id = plr.inventory[itemIndex]?.id ?: return
        if (takesSets(weapon)) {
            chargeSets(plr, weapon, weaponIndex)
            return
        }
        val hold = acceptingHold(plr, weapon, id) ?: return
        if (plr.inventory.computeAmountForId(id) == 1) {
            load(plr, weaponIndex, id, 1)
            return
        }
        plr.overlays.open(object : NumberInput() {
            override fun input(player: Player, value: Int) {
                if (value <= 0) return
                val index = find(player, weapon, weaponIndex) ?: return
                val amount = minOf(value, player.inventory.computeAmountForId(id))
                if (amount == 0) {
                    player.sendMessage("You no longer have any ${hold.name().lowercase()} to load.")
                    return
                }
                load(player, index, id, amount)
            }
        })
    }

    /**
     * Tells [plr] what is inside the weapon at [index] and how many charges that makes.
     */
    fun check(plr: Player, index: Int) {
        val weapon = plr.inventory[index] ?: return
        val contents = ChargedWeapons.contents(weapon)
        if (contents.isEmpty()) {
            sendEmpty(plr, weapon)
            return
        }
        plr.sendMessage("Your ${weapon.itemDef.name} holds ${describe(contents)}. " +
                                "It has ${charges(weapon)}.")
    }

    /**
     * Asks [plr] whether to take everything out of the weapon at [index].
     */
    fun askUncharge(plr: Player, index: Int) {
        val weapon = plr.inventory[index] ?: return
        val contents = ChargedWeapons.contents(weapon)
        if (contents.isEmpty()) {
            sendEmpty(plr, weapon)
            return
        }
        val outcome = if (destroys(weapon)) "destroys the ${describe(contents)} inside" else "gives you back ${describe(contents)}"
        plr.newDialogue()
            .text("Uncharging your ${weapon.itemDef.name} $outcome.")
            .options("Uncharge it.", { uncharge(it, weapon, index) },
                     "Keep it charged.", { it.overlays.closeWindows() })
            .open()
    }

    /**
     * Moves everything inside [weapon] to the inventory and leaves the empty weapon. Nothing changes if the weapon is
     * no longer in the inventory or if the items do not fit. The items are lost if the weapon [destroys] them.
     */
    private fun uncharge(plr: Player, weapon: Item, preferredIndex: Int) {
        plr.overlays.closeWindows()
        val index = find(plr, weapon, preferredIndex) ?: return
        val result = ChargedWeapons.unload(weapon)
        val items = if (destroys(weapon)) emptyList() else result.items
        if (!plr.inventory.hasSpaceForAll(items)) {
            plr.sendMessage("You do not have enough room in your inventory to uncharge that.")
            return
        }
        plr.inventory[index] = result.weapon
        plr.inventory.addAll(items)
        plr.sendMessage("You uncharge your ${result.weapon.itemDef.name}.")
    }

    /**
     * Whether uncharging [weapon] loses what is inside.
     */
    private fun destroys(weapon: Item): Boolean =
        ChargedWeaponDefinition.get(weapon.id).map { it.unchargeDestroys() }.orElse(false)

    /**
     * Whether every attack of [weapon] takes something from several holds, so that they are only filled together.
     */
    private fun takesSets(weapon: Item): Boolean {
        val holds = ChargedWeaponDefinition.get(weapon.id).orElse(null)?.holds() ?: return false
        return holds.size > 1 && holds.none { it.ammo() } && holds.all { it.items().size == 1 }
    }

    /**
     * How many more attacks the inventory of [plr] can put into [weapon], which takes several items for each.
     */
    private fun setsToLoad(plr: Player, weapon: Item): Int {
        val contents = ChargedWeapons.contents(weapon)
        return ChargedWeaponDefinition.get(weapon.id).orElseThrow().holds().minOf { hold ->
            val id = hold.items().first()
            val free = hold.capacity() - contents.filter { it.id == id }.sumOf { it.amount }
            minOf(free, plr.inventory.computeAmountForId(id)) / hold.perUse()
        }
    }

    /**
     * Asks [plr] how many charges to put into [weapon], and takes the items of all of its holds for them.
     */
    private fun chargeSets(plr: Player, weapon: Item, weaponIndex: Int) {
        val holds = ChargedWeaponDefinition.get(weapon.id).orElseThrow().holds()
        if (setsToLoad(plr, weapon) == 0) {
            if (holds.any { it.capacity() / it.perUse() <= ChargedWeapons.chargesLeft(weapon) }) {
                plr.sendMessage("Your ${weapon.itemDef.name} can not hold any more charges.")
            } else {
                val costs = holds.map { "${it.perUse()} x ${itemDef(it.items().first()).name}" }
                plr.sendMessage("Each charge of your ${weapon.itemDef.name} takes ${costs.joinToString(", ")}.")
            }
            return
        }
        plr.overlays.open(object : NumberInput() {
            override fun input(player: Player, value: Int) {
                if (value <= 0) return
                val index = find(player, weapon, weaponIndex) ?: return
                val sets = minOf(value, setsToLoad(player, weapon))
                if (sets <= 0) {
                    player.sendMessage("You no longer have what a charge takes.")
                    return
                }
                loadSets(player, index, holds.associate { it.items().first() to it.perUse() * sets })
            }
        })
    }

    /**
     * Moves [amounts], by item id, from the inventory of [plr] into the weapon in slot [index].
     */
    private fun loadSets(plr: Player, index: Int, amounts: Map<Int, Int>) {
        var weapon = plr.inventory[index] ?: return
        for ((id, amount) in amounts) {
            val result = ChargedWeapons.load(weapon, id, amount)
            if (result.loaded > 0 && plr.inventory.remove(Item(id, result.loaded))) weapon = result.weapon
        }
        plr.inventory[index] = weapon
        plr.sendMessage("Your ${weapon.itemDef.name} now has ${charges(weapon)}.")
    }

    private fun optionsOf(id: Int): List<String> = ItemDefinition.ALL.get(id).map { it.inventoryActions }.orElse(null).orEmpty()

    /**
     * Whether an item with these [options] has another one than [option] in [slot], such as "Dismantle" on a weapon without
     * its charges.
     */
    internal fun hasOther(options: List<String>, slot: Int, option: String): Boolean {
        val text = options.getOrNull(slot - 1)
        return text != null && text != "null" && text != option
    }

    private fun onOption(slot: Int, weaponId: Int, action: (Player, Int) -> Unit) {
        when (slot) {
            1 -> item1(weaponId) { action(plr, index) }
            2 -> item2(weaponId) { action(plr, index) }
            3 -> item3(weaponId) { action(plr, index) }
            4 -> item4(weaponId) { action(plr, index) }
        }
    }

    /**
     * The hold of [weapon] that the item [id] can go into, or `null`. Tells [plr] why when the hold can not take it.
     */
    private fun acceptingHold(plr: Player, weapon: Item, id: Int): ChargedWeaponDefinition.Hold? {
        val definition = ChargedWeaponDefinition.get(weapon.id).orElse(null) ?: return null
        val hold = definition.holdFor(id).orElse(null) ?: return null
        val held = ChargedWeapons.contents(weapon).filter { it.id in hold.items() }
        val other = held.firstOrNull { it.id != id }
        if (other != null) {
            val otherName = StringUtils.addPlural(other.itemDef.name.lowercase())
            plr.sendMessage("Your ${weapon.itemDef.name} already holds $otherName. Uncharge it first.")
            return null
        }
        if (held.sumOf { it.amount } >= hold.capacity()) {
            plr.sendMessage("Your ${weapon.itemDef.name} can not hold any more ${hold.name().lowercase()}.")
            return null
        }
        return hold
    }

    /**
     * Loads up to [amount] of the item [id] into the weapon at [index], in one step with taking them away.
     */
    private fun load(plr: Player, index: Int, id: Int, amount: Int) {
        val result = ChargedWeapons.load(plr.inventory[index] ?: return, id, amount)
        if (result.loaded == 0) {
            sendActivation(plr, plr.inventory[index] ?: return, id)
            return
        }
        plr.inventory.remove(Item(id, result.loaded))
        plr.inventory[index] = result.weapon
        plr.sendMessage("Your ${result.weapon.itemDef.name} now has ${charges(result.weapon)}.")
    }

    /**
     * The inventory index of [weapon], or `null` if it is no longer there. A charged weapon has to be the same object.
     * Empty weapons of one id can not be told apart, so any of them will do.
     */
    private fun find(plr: Player, weapon: Item, preferredIndex: Int): Int? {
        fun matches(index: Int): Boolean {
            val item = plr.inventory[index] ?: return false
            return if (weapon is DynamicItem) item === weapon else item !is DynamicItem && item.id == weapon.id
        }
        return if (matches(preferredIndex)) preferredIndex else
            (0 until plr.inventory.capacity()).firstOrNull(::matches)
    }

    /**
     * Tells [plr] how much of [id] the empty [weapon] needs before it works.
     */
    private fun sendActivation(plr: Player, weapon: Item, id: Int) {
        val hold = ChargedWeaponDefinition.get(weapon.id).flatMap { it.holdFor(id) }.orElse(null) ?: return
        if (hold.activation() > 0 && !ChargedWeapons.isCharged(weapon)) {
            plr.sendMessage("You need at least ${numF(hold.activation())} ${hold.name()} to activate that.")
        }
    }

    private fun sendEmpty(plr: Player, weapon: Item) = plr.sendMessage("Your ${weapon.itemDef.name} is empty.")

    private fun charges(weapon: Item): String {
        val charges = ChargedWeapons.chargesLeft(weapon)
        return when {
            charges == 1 -> "1 charge"
            charges == 0 && ChargedWeapons.isCharged(weapon) -> "no charges, and needs more to attack"
            else -> "$charges charges"
        }
    }

    private fun describe(items: List<Item>) = items.joinToString(" and ") { "${it.amount} x ${it.itemDef.name}" }
}
