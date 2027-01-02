package api.combat.death.dsl

import api.bot.isRealBot
import api.collectionlog.CollectionLog

import api.combat.death.PlayerDeathItems
import api.drops.BossLootBroadcast
import api.drops.DropTableHandler
import api.drops.DropTableHandler.getDropTable
import api.drops.MergedDropTable
import api.killcount.KillCounts
import api.killcount.LootShare
import api.predef.*
import api.predef.ext.*
import engine.bot.speech.BotReactions
import game.bot.scripts.combat.LairRaids
import game.combat.npcHooks.CaveKrakens
import game.content.wildernessGodWars.WildernessGodWars
import game.content.ragAndBoneMan.RagAndBoneMan
import game.content.treasureTrails.TreasureTrails
import game.content.treasureTrails.EasyClues
import io.luna.game.model.chunk.ChunkUpdatableView
import io.luna.game.model.item.DeathGroundItem
import io.luna.game.model.item.GroundItem
import io.luna.game.model.item.Item
import io.luna.game.model.item.ItemContainer
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player

/**
 * A receiver class used during the **main death stage** of a [DeathHookReceiver].
 *
 * This receiver defines actions that must occur when the mob actually dies, such as dropping items and
 * unregistration.
 *
 * @property receiver The [DeathHookReceiver] providing the current death context.
 * @see DeathHookReceiver
 * @author lare96
 */
class DeathReceiver<T : Mob>(val receiver: DeathHookReceiver<T>) {

    /**
     * Removes all tradeable items from a player's inventory and equipment, optionally sorting them by value.
     *
     * This is used to collect and prepare items for the death-drop sequence, ensuring that non-tradeable or
     * protected items remain untouched.
     *
     * @receiver A [DeathReceiver] operating on a [Player] entity.
     * @param sort Whether to sort the removed items by their in-game value (default: `true`).
     * @return An [ArrayList] containing all removed and collected items.
     */
    fun DeathReceiver<Player>.removeAll(sort: Boolean = true): ArrayList<Item> {

        /**
         * Internal helper that removes all tradeable items from a given container.
         *
         * @param container The [ItemContainer] to remove items from.
         * @param items The mutable list collecting removed items.
         */
        fun removeItems(container: ItemContainer, items: ArrayList<Item>) {
            container.forIndexedItems { index, item ->
                if (item != null && PlayerDeathItems.canBeLost(item) &&
                    !PlayerDeathItems.isProtectedBotTeamCape(receiver.victim, item)) {
                    items.add(item)
                    container.set(index, null)
                }
            }
        }

        val removed = ArrayList<Item>()
        removeItems(receiver.victim.inventory, removed)
        removeItems(receiver.victim.equipment, removed)

        if (sort) {
            removed.sortWith(PlayerDeathItems.ECONOMY_VALUE_COMPARATOR)
        }
        return removed
    }

    /**
     * Retrieves the merged drop table associated with the NPC victim of this death event.
     *
     * @receiver A [DeathReceiver] operating on an [Npc] entity.
     * @return A [MergedDropTable] if one exists for the NPC, or `null` if none is found.
     */
    fun DeathReceiver<Npc>.getDropTable(): MergedDropTable? {
        return getDropTable(receiver.victim)
    }

    /**
     * Rolls the NPC’s drop table and spawns the resulting items into the world.
     *
     * This function simulates the full drop sequence following an NPC’s death:
     * - Retrieves and rolls the NPC’s drop table.
     * - Determines the appropriate visibility view (local if a player killed it, or global otherwise).
     * - Spawns all resulting [GroundItem] entities in the world at the NPC’s position.
     * - Tells nearby players what a boss dropped for the player who got the kill.
     * - Gives the other fighters of a boss that shares its kill loot of their own, or splits it by their damage.
     *
     * @receiver A [DeathReceiver] operating on an [Npc] entity.
     */
    fun DeathReceiver<Npc>.drop() {
        val shares = KillCounts.shares(receiver.victim)
        if (shares.isNotEmpty()) return dropForShares(shares)
        val source = receiver.source
        val loot = if (source is Player && source.isEventBot) emptyList() else dropForKiller()
        dropForFighters(loot)
    }

    /**
     * Drops what the player who got the kill receives, or everybody if there is no such player.
     *
     * @return What was dropped.
     */
    private fun DeathReceiver<Npc>.dropForKiller(): List<Item> {
        val source = receiver.source
        val victim = receiver.victim
        val loot = ArrayList<Item>()
        if (source is Player) RagAndBoneMan.drop(source, victim)
        if (source is Player) loot += TreasureTrails.drop(source, victim)
        val table = getDropTable(victim)
        if (table != null) loot += place(victim, source, table.roll(victim, source))
        if (source is Player) {
            WildernessGodWars.key(source, victim)?.let { loot += place(victim, source, listOf(it)) }
        }
        if (source is Player) BossLootBroadcast.announce(source, victim, loot)
        return loot
    }

    /**
     * Rolls the table once for each of [shares] and drops their part of it. Only the roll of the top fighter can give a
     * unique drop, and the one who gets it is drawn by damage. Nearby players are told about the loot of the top fighter and
     * about the unique drop.
     */
    private fun DeathReceiver<Npc>.dropForShares(shares: List<LootShare.Share>) {
        val victim = receiver.victim
        val table = getDropTable(victim)
        val uniques = DropTableHandler.getNpcDropTables().uniques[victim.id].orEmpty()
        val top = shares.first().player
        val rolls = shares.associateWith { table?.roll(victim, it.player).orEmpty() }
        val unique = rolls.getValue(shares.first()).firstOrNull { it.id in uniques }
        val winner = if (unique == null) null else LootShare.winner(shares, rand().nextDouble())

        RagAndBoneMan.drop(top, victim)
        for ((share, rolled) in rolls) {
            val player = share.player
            val loot = ArrayList<Item>()
            if (player === top) loot += TreasureTrails.drop(player, victim)
            val own = rolled.filterNot { it.id in uniques }.mapNotNull { share.of(it, rand().nextDouble()) }
            loot += place(victim, player, if (player === winner) own + listOfNotNull(unique) else own)
            if (player === top || player === winner) BossLootBroadcast.announce(player, victim, loot)
        }
    }

    /**
     * Rolls the table for fighters once for every player who shares the kill without owning its loot. All rolls of a kill
     * together, with [killerLoot], give at most one unique drop. Nearby players are only told about that one.
     *
     * @param killerLoot What was dropped for the player who got the kill.
     */
    private fun DeathReceiver<Npc>.dropForFighters(killerLoot: List<Item>) {
        val victim = receiver.victim
        val table = DropTableHandler.getFighterTable(victim.id) ?: return
        val uniques = DropTableHandler.getNpcDropTables().uniques[victim.id].orEmpty()
        var uniqueDropped = killerLoot.any { it.id in uniques }
        for (fighter in KillCounts.othersWhoFought(victim, receiver.source)) {
            if (fighter.isEventBot) continue
            val rolled = table.roll(victim, fighter).filterNot { uniqueDropped && it.id in uniques }
            val loot = place(victim, fighter, rolled)
            if (loot.any { it.id in uniques }) {
                uniqueDropped = true
                BossLootBroadcast.announce(fighter, victim, loot)
            }
        }
    }

    /**
     * Puts [rolled] on the ground where [victim] died, or at the feet of an [owner] nearby for a cave kraken. Only
     * [owner] sees it at first, or everybody if that is no player.
     *
     * @return The items that were put there, which can be fewer than [rolled].
     */
    private fun place(victim: Npc, owner: Mob?, rolled: List<Item>): List<Item> {
        val view = if (owner is Player)
            ChunkUpdatableView.localView(owner)
        else
            ChunkUpdatableView.globalView()
        val position = CaveKrakens.lootPosition(victim, owner)

        val placed = ArrayList<Item>()
        var reacted = false
        var clueDropped = false
        for (rolledItem in rolled.map { WildernessGodWars.dropped(victim, it) }) {
            val item = TreasureTrails.nativeDrop(owner as? Player, victim.id, rolledItem) ?: continue
            if (item.id in EasyClues.trailItems) {
                if (clueDropped) continue
                clueDropped = true
            }
            if (owner.isRealBot() && !reacted && world.economy.getPrice(item.id) > 10_000) {
                // React to receiving a rare drop.
                BotReactions.reactToRareDrop(owner, item)
                reacted = true
            }
            world.addItem(DeathGroundItem(ctx, item.id, item.amount, position, view, victim))
            placed += item
            LairRaids.live.dropped(position, item)
            CollectionLog.looted(owner, victim, item)
        }
        return placed
    }
}
