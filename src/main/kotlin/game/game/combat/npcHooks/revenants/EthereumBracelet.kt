package game.combat.npcHooks.revenants

import api.item.charge.ChargedWeapons
import api.predef.*
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Item
import io.luna.game.model.item.ItemContainer
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.combat.damage.CombatDamage

/**
 * The bracelet of ethereum. With [RevenantWeapons.ETHER] inside it takes [REDUCTION] percent off the damage of every
 * attack of a revenant, for one ether each, and revenants leave its wearer alone until they are attacked. A death always
 * takes it, see [api.combat.death.PlayerDeathItems].
 *
 * @author cbartram
 */
object EthereumBracelet {

    const val UNCHARGED = 8136
    const val CHARGED = 8138

    val IDS = setOf(UNCHARGED, CHARGED)

    /**
     * The percentage of the damage that it stops.
     */
    const val REDUCTION = 75

    /**
     * The ether that somebody gets for an uncharged bracelet.
     */
    const val DISMANTLED = 250

    /**
     * Whether [plr] wears a bracelet with ether inside.
     */
    @JvmStatic
    fun protects(plr: Player): Boolean {
        val worn = plr.equipment[Equipment.HANDS] ?: return false
        return worn.id == CHARGED && ChargedWeapons.chargesLeft(worn) > 0
    }

    /**
     * The ether inside the bracelet that [plr] wears, carries or has in the bank.
     */
    fun etherOf(plr: Player): Int =
        find(listOf(plr.equipment, plr.inventory, plr.bank), CHARGED)?.let { (place, index) ->
            ChargedWeapons.chargesLeft(place[index])
        } ?: 0

    /**
     * Moves the bracelet that [plr] wears to the bank, if it has room.
     */
    fun store(plr: Player) {
        val worn = plr.equipment[Equipment.HANDS]?.takeIf { it.id in IDS } ?: return
        if (plr.bank.hasSpaceFor(worn) && plr.bank.add(worn)) plr.equipment[Equipment.HANDS] = null
    }

    /**
     * Whether [npc] is a revenant that does not attack [plr] on sight because of the bracelet.
     */
    @JvmStatic
    fun calms(npc: Npc, plr: Player): Boolean = npc.id in Revenants.IDS && protects(plr)

    /**
     * The [damage] of a revenant's attack after the bracelet of its victim, which loses an ether by it.
     */
    fun absorb(damage: CombatDamage?): CombatDamage? {
        val victim = damage?.victim as? Player ?: return damage
        if (!protects(victim) || ChargedWeapons.use(victim, slot = Equipment.HANDS) == null) return damage
        if (!protects(victim)) victim.sendMessage("Your bracelet of ethereum has run out of ether.")
        return if (damage.rawAmount > 0) damage.cappedAt(damage.rawAmount * (100 - REDUCTION) / 100) else damage
    }

    /**
     * Takes the uncharged bracelet at [index] of the inventory of [plr] apart.
     */
    fun dismantle(plr: Player, index: Int) {
        if (plr.inventory[index]?.id != UNCHARGED) return
        plr.inventory[index] = null
        plr.inventory.add(Item(RevenantWeapons.ETHER, DISMANTLED))
        plr.sendMessage("You take the bracelet apart and get $DISMANTLED revenant ether.")
    }

    /**
     * Puts the ether that [plr] carries, and with [bank] also the ether in the bank, into their bracelet, wherever it is.
     *
     * @return Whether the bracelet has any ether inside afterwards.
     */
    fun topUp(plr: Player, bank: Boolean): Boolean {
        val places = listOfNotNull(plr.equipment, plr.inventory, plr.bank.takeIf { bank })
        val (place, index) = find(places, CHARGED) ?: find(places, UNCHARGED) ?: return false
        val bracelet = place[index] ?: return false
        val sources = listOfNotNull(plr.inventory, plr.bank.takeIf { bank })
        val ether = sources.sumOf { it.computeAmountForId(RevenantWeapons.ETHER) }
        val result = ChargedWeapons.load(bracelet.withAmount(1).takeIf { bracelet.id == UNCHARGED } ?: bracelet,
                                         RevenantWeapons.ETHER, ether)
        if (result.loaded == 0) return ChargedWeapons.chargesLeft(bracelet) > 0
        if (bracelet.amount > 1) {
            if (!place.hasSpaceFor(result.weapon)) return false
            place[index] = bracelet.withAmount(bracelet.amount - 1)
            place.add(result.weapon)
        } else {
            place[index] = result.weapon
        }
        var left = result.loaded
        for (source in sources) {
            val amount = minOf(left, source.computeAmountForId(RevenantWeapons.ETHER))
            if (amount > 0 && source.remove(Item(RevenantWeapons.ETHER, amount))) left -= amount
        }
        return true
    }

    private fun find(places: List<ItemContainer>, id: Int): Pair<ItemContainer, Int>? = places.firstNotNullOfOrNull { place ->
        (0 until place.capacity()).firstOrNull { place[it]?.id == id }?.let { place to it }
    }
}
