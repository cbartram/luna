package engine.coins

import engine.exchange.ExchangeOffer

import io.luna.game.model.item.GroundItem
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.bot.Bot

/**
 * Counts the coins that enter and leave the world.
 *
 * Coins are made when they did not exist before and somebody gets them, and removed when they stop existing. Coins
 * that only change hands (trades, duels, the Grand Exchange) or lie somewhere else for a while (bank, offers, stakes,
 * the ground) are neither. Coins that a monster drops are made when they are picked up, so that those nobody takes
 * never count. Coins that a player dropped or lost at a death are removed when they vanish from the ground.
 *
 * Every change of the coins in an inventory or a bank is observed. Code that knows why a change happens says so with
 * [made], [removed] or [moved]. What nobody explains is [CoinSource.OTHER] when it is taken with [drain]: made if the
 * account gained it, removed if it lost it. So coins that are moved by hand and come back within the time between two
 * calls of [drain] count for nothing.
 *
 * Bots and real players are counted apart. Temporary bots are left out. Safe to call from any thread.
 *
 * @author cbartram
 */
class CoinLedger {

    companion object {

        private const val COINS = 995

        /**
         * The ledger of the running world.
         */
        @JvmField
        val live = CoinLedger()

        private fun coinsOf(item: Item?): Long = if (item?.id == COINS) item.amount.toLong() else 0L
    }

    /**
     * The change of an account's coins that nothing has explained yet.
     */
    private class Pending(val bot: Boolean) {
        var coins = 0L
    }

    private val pending = HashMap<String, Pending>()

    private var bots = HashMap<CoinSource, CoinFlow>()

    private var players = HashMap<CoinSource, CoinFlow>()

    /**
     * What the offers of each account held at the last [drain].
     */
    private var held: Map<String, Long> = emptyMap()

    /**
     * A slot of an inventory or a bank has changed.
     */
    fun changed(player: Player, old: Item?, new: Item?) {
        val delta = coinsOf(new) - coinsOf(old)
        if (delta != 0L) observed(player, delta)
    }

    /**
     * Coins that an account keeps elsewhere, such as a stake, have changed by [delta].
     */
    @Synchronized
    fun observed(player: Player, delta: Long) {
        if (delta != 0L) account(player)?.let { it.coins += delta }
    }

    /**
     * A player was given [amount] new coins.
     */
    @Synchronized
    fun made(player: Player, source: CoinSource, amount: Long) {
        if (amount <= 0) return
        val account = account(player) ?: return
        flow(account.bot, source).made += amount
        account.coins -= amount
    }

    /**
     * A new player was given a starter kit.
     */
    fun started(player: Player, items: List<Item>) {
        made(player, CoinSource.STARTER, items.sumOf { coinsOf(it) })
    }

    /**
     * A thief was given loot.
     */
    fun stolen(player: Player, loot: List<Item>) {
        made(player, CoinSource.THIEVING, loot.sumOf { coinsOf(it) })
    }

    /**
     * [amount] coins of a player have stopped existing.
     */
    @Synchronized
    fun removed(player: Player, source: CoinSource, amount: Long) {
        if (amount <= 0) return
        val account = account(player) ?: return
        flow(account.bot, source).removed += amount
        account.coins += amount
    }

    /**
     * The coins of a player have changed by [delta] without any being made or removed.
     */
    @Synchronized
    fun moved(player: Player, delta: Long) {
        if (delta != 0L) account(player)?.let { it.coins -= delta }
    }

    /**
     * Two players have traded: [given] went from the first to the second, [received] the other way.
     */
    fun traded(player: Player, other: Player, given: Iterable<Item?>, received: Iterable<Item?>) {
        val delta = received.sumOf { coinsOf(it) } - given.sumOf { coinsOf(it) }
        moved(player, delta)
        moved(other, -delta)
    }

    /**
     * A trade of the Grand Exchange has moved [value] coins from what the offer of the buyer holds to what waits for
     * the seller, less the [tax]. Either name is `null` if it is not to be counted.
     */
    @Synchronized
    fun filled(buyer: String?, buyerIsBot: Boolean, seller: String?, sellerIsBot: Boolean, value: Long, tax: Long) {
        if (buyer != null) account(buyer, buyerIsBot).coins += value
        if (seller != null) {
            val account = account(seller, sellerIsBot)
            account.coins -= value
            if (tax > 0) {
                flow(account.bot, CoinSource.TAX).removed += tax
                account.coins += tax
            }
        }
    }

    /**
     * A drop has been added to the ground.
     */
    fun dropped(item: GroundItem) {
        if (item.id != COINS || item.holdsNewCoins()) return
        item.coinOwner?.let { moved(it, -item.amount.toLong()) }
    }

    /**
     * A player takes a drop from the ground.
     */
    fun pickedUp(player: Player, item: GroundItem) {
        if (item.id != COINS) return
        if (item.holdsNewCoins()) made(player, CoinSource.DROPS, item.amount.toLong())
        else moved(player, item.amount.toLong())
    }

    /**
     * A drop has vanished from the ground without anybody taking it.
     */
    @Synchronized
    fun vanished(item: GroundItem) {
        if (item.id != COINS || item.holdsNewCoins()) return
        val owner = item.coinOwner ?: return
        if (owner.isTemporaryBot()) return
        flow(owner is Bot, CoinSource.GROUND).removed += item.amount.toLong()
    }

    /**
     * Sets what the offers of each account hold now, before anything changes them.
     */
    @Synchronized
    fun startingWith(offers: Map<String, Long>) {
        held = offers
    }

    /**
     * Takes everything counted since the last call.
     *
     * @param offers The coins that the offers of each account hold now.
     * @param isBot Whether an account that only has offers is a bot.
     */
    @Synchronized
    fun drain(offers: Map<String, Long>, isBot: (String) -> Boolean): CoinFlows {
        for (name in offers.keys + held.keys) {
            val delta = (offers[name] ?: 0L) - (held[name] ?: 0L)
            if (delta != 0L) (pending[name] ?: account(name, isBot(name))).coins += delta
        }
        held = offers
        for (account in pending.values) {
            if (account.coins > 0) flow(account.bot, CoinSource.OTHER).made += account.coins
            else if (account.coins < 0) flow(account.bot, CoinSource.OTHER).removed -= account.coins
        }
        pending.clear()
        return CoinFlows(bots, players).also {
            bots = HashMap()
            players = HashMap()
        }
    }

    private fun account(name: String, bot: Boolean): Pending = pending.getOrPut(name) { Pending(bot) }

    private fun account(player: Player): Pending? =
        if (player.isTemporaryBot()) null else (player.username as String?)?.let { account(it, player is Bot) }

    private fun Player.isTemporaryBot() = this is Bot && isTemporary

    private fun flow(bot: Boolean, source: CoinSource): CoinFlow =
        (if (bot) bots else players).getOrPut(source) { CoinFlow() }
}

/**
 * The coins of one source.
 *
 * @author cbartram
 */
class CoinFlow(var made: Long = 0, var removed: Long = 0)

/**
 * What was made and removed in some stretch of time, by bots and by real players.
 *
 * @author cbartram
 */
class CoinFlows(val bots: Map<CoinSource, CoinFlow>, val players: Map<CoinSource, CoinFlow>)

/**
 * The coins that the offers of each account hold, what waits to be collected included.
 */
fun offerCoins(offers: Iterable<ExchangeOffer>): Map<String, Long> {
    val coins = HashMap<String, Long>()
    for (offer in offers) {
        val held = offer.heldCoins + offer.readyCoins
        if (held != 0L) coins.merge(offer.account, held, Long::plus)
    }
    return coins
}
