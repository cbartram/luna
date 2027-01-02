package api.combat.death

import api.bot.isRealBot
import api.item.charge.ChargedWeapons
import game.combat.npcHooks.revenants.EthereumBracelet
import game.content.revenantCaves.AncientArtefact
import api.predef.world
import engine.combat.prayer.CombatPrayer
import game.combat.npcHooks.KrakenWeapons
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.PlayerRights
import io.luna.game.model.mob.SkullIcon
import io.luna.game.model.mob.bot.brain.BotPkPreference

/**
 * Shares death item retention rules with read-only loadout planning and preserves bot clan capes.
 * Bot team capes return to their owner's bank before death hooks; other non-tradeable items stay in their containers.
 * Tradeable stacks are ordered by unnoted base value;
 * each protection slot retains one unit, allowing several units from the same valuable stack to be protected.
 * Controller-specific deaths and essence pouch destruction are handled by their owning content.
 *
 * @author lare96
 */
object PlayerDeathItems {

    /**
     * A [Comparator] that sorts items by economy value.
     */
    val ECONOMY_VALUE_COMPARATOR =
        Comparator.comparingLong<Item> { item ->
            if (item.id == KrakenWeapons.ABYSSAL_TENTACLE) {
                world.economy.getPrice(KrakenWeapons.ABYSSAL_WHIP) + world.economy.getPrice(KrakenWeapons.KRAKEN_TENTACLE)
            } else {
                world.economy.getPrice(ChargedWeapons.unload(item).weapon.id)
            }
        }.reversed()

    /**
     * Whether a death can take [item] from its owner. A charged weapon goes by its empty weapon, and an abyssal tentacle
     * by the kraken tentacle that is left of it.
     */
    fun canBeLost(item: Item): Boolean = item.id == KrakenWeapons.ABYSSAL_TENTACLE ||
        ChargedWeapons.unload(item).weapon.itemDef.isTradeable

    /**
     * What [item] turns into when it is lost. A charged weapon gives the empty weapon and each kind of item inside,
     * an abyssal tentacle only the kraken tentacle, and any other item is itself.
     */
    fun fallApart(item: Item): List<Item> {
        if (item.id == KrakenWeapons.ABYSSAL_TENTACLE) return listOf(Item(KrakenWeapons.KRAKEN_TENTACLE))
        val (weapon, contents) = ChargedWeapons.unload(item)
        return listOf(weapon) + contents
    }

    /**
     * Identifies an autonomous bot's carried team cape, including bank notes of a native team cape.
     * Clan membership stays in the external registry and does not depend on the item's current container.
     */
    fun isProtectedBotTeamCape(player: Player, item: Item): Boolean = player.isRealBot() &&
        BotPkPreference.isTeamCape(item.itemDef.unnotedId.orElse(item.id))

    /**
     * Returns carried team capes to their bot owner's bank before any death hook can remove or drop them.
     * Notes become unnoted bank stock. Each original slot is cleared only after its full quantity was banked;
     * a full bank or overflowing stack leaves the cape in its original container, protected from death removal.
     */
    fun bankBotTeamCapes(player: Player) {
        if (!player.isRealBot()) return
        val bank = player.bank
        for (container in listOf(player.inventory, player.equipment)) {
            container.forIndexedItems { index, item ->
                if (item != null && item.amount > 0 && isProtectedBotTeamCape(player, item)) {
                    val unnoted = item.withId(item.itemDef.unnotedId.orElse(item.id))
                    if (bank.computeSpaceFor(unnoted) <= bank.computeRemainingSize() && bank.add(unnoted)) {
                        container[index] = null
                    }
                }
            }
        }
    }

    /**
     * Regular players and moderators lose items in production; administrators and developers are protected.
     * Beta mode enables item loss for every rank, matching the default hook's documented administrator exception.
     */
    fun losesItems(player: Player, betaMode: Boolean): Boolean =
        betaMode || player.rights < PlayerRights.ADMINISTRATOR

    /**
     * Tradeable items returned to inventory and those dropped, without changing the supplied containers.
     *
     * @author lare96
     */
    data class Selection(val kept: List<Item>, val lost: List<Item>)

    /**
     * Returns the number of protected item units under the default hook's current skull and prayer rules.
     */
    fun keepCount(player: Player): Int = (if (player.skullIcon == SkullIcon.WHITE) 0 else 3) +
        if (player.combat.prayers.isActive(CombatPrayer.PROTECT_ITEM)) 1 else 0

    /**
     * Partitions a snapshot using native base-value ordering, independently of economy guide prices.
     * Equal values preserve input order, so callers supply inventory before equipment as the death hook does.
     * Empty stacks never consume a protection slot. Input items and containers are not mutated.
     * Protection is spent on individual units of the most valuable remaining stack before considering cheaper
     * items, matching repeated one-item selection in the reference death handler. Stacks are split by quantity
     * without expanding them, so even maximum-size stacks need only one iteration each. A bracelet of ethereum and an
     * ancient artefact, noted or not, are never kept.
     */
    fun select(items: Iterable<Item>, keepCount: Int): Selection {
        require(keepCount >= 0)
        val (neverKept, others) = items.filter { it.amount > 0 && canBeLost(it) }
            .partition { it.id in EthereumBracelet.IDS || it.id in AncientArtefact.IDS }
        val sorted = others.sortedWith(ECONOMY_VALUE_COMPARATOR)
        val kept = ArrayList<Item>()
        val lost = ArrayList<Item>(neverKept)
        var remaining = keepCount
        for (item in sorted) {
            val protectedAmount = minOf(item.amount, remaining)
            if (protectedAmount > 0) {
                kept += item.withAmount(protectedAmount)
                remaining -= protectedAmount
            }
            if (protectedAmount < item.amount) lost += item.addAmount(-protectedAmount)
        }
        return Selection(kept, lost)
    }

    /**
     * Hands kept items back to [player], first into the inventory and then into the bank, in the order of [kept].
     * Untradeable items stay in the inventory through a death, so kept items that were worn may find it full.
     * The bank takes them in the Wilderness as well, so that protected items never end up beside the killer.
     *
     * @return The items that fit in neither container. The caller decides where they go.
     */
    fun returnKept(player: Player, kept: List<Item>): List<Item> {
        val overflow = kept.filterNot { player.inventory.hasSpaceFor(it) && player.inventory.add(it) }
        val (banked, unplaced) = overflow.partition { player.bank.hasSpaceFor(it) && player.bank.add(it) }
        if (banked.isNotEmpty()) {
            player.sendMessage("Kept items that did not fit in your inventory are now in your bank.")
        }
        return unplaced
    }
}
